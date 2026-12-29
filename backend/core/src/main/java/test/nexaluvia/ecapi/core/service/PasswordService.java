package test.nexaluvia.ecapi.core.service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import test.nexaluvia.ecapi.core.client.PasswordCompromiseChecker;
import test.nexaluvia.ecapi.core.component.ApplicationWarningLog;
import test.nexaluvia.ecapi.core.exception.BusinessException;

/** AUTH01: password calculation only. Caller manages identity, MFA, transactions and sessions. */
public final class PasswordService {
    private static final Pattern BCRYPT_HASH =
            Pattern.compile("\\{bcrypt\\}\\$2[aby]\\$(0[4-9]|[12][0-9]|3[01])\\$[./A-Za-z0-9]{53}");
    private static final Pattern PRINTABLE_ASCII = Pattern.compile("[ -~]+");
    private static final Pattern LETTER = Pattern.compile("[A-Za-z]");
    private static final Pattern DIGIT = Pattern.compile("[0-9]");

    public enum AccountType {
        MEMBER(8), ADMIN(12);

        private final int minimum;

        AccountType(int minimum) {
            this.minimum = minimum;
        }
    }

    private final PasswordEncoder encoder;
    private final PasswordCompromiseChecker checker;
    private final Semaphore permits;
    private final Duration wait;
    private final SecureRandom random;
    private final String dummyHash;

    /** Use a single service instance for the application: strength 10, four concurrent calculations. */
    public PasswordService(PasswordCompromiseChecker checker) {
        this(bcrypt(10), checker, new Semaphore(4), Duration.ofSeconds(1), new SecureRandom());
    }

    // Package-level injection allows deterministic saturation testing without weakening production defaults.
    PasswordService(PasswordEncoder encoder, PasswordCompromiseChecker checker,
            Semaphore permits, Duration wait, SecureRandom random) {
        this.encoder = Objects.requireNonNull(encoder);
        this.checker = Objects.requireNonNull(checker);
        this.permits = Objects.requireNonNull(permits);
        this.wait = Objects.requireNonNull(wait);
        this.random = Objects.requireNonNull(random);
        this.dummyHash = calculate(() -> encoder.encode(randomValue()));
    }

    static PasswordEncoder bcrypt(int strength) {
        // Explicit allowlist, not PasswordEncoderFactories: do not enable noop or unverified legacy schemes.
        return new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder(strength)));
    }

    /** Local requirements apply only to new or explicitly reset passwords, not migrated login credentials. */
    public static boolean validNewPassword(AccountType type, String raw) {
        Objects.requireNonNull(type);
        return raw != null && raw.length() >= type.minimum && raw.length() <= 64
                && PRINTABLE_ASCII.matcher(raw).matches()
                && LETTER.matcher(raw).find() && DIGIT.matcher(raw).find();
    }

    /** AP0021/AP0027. No DB transaction or external credentials are required here. */
    public String prepareNewPassword(AccountType type, String raw) {
        requireOutsideTransaction();
        if (!validNewPassword(type, raw)) throw new BusinessException("E4004");

        PasswordCompromiseChecker.Result decision;
        try {
            decision = Objects.requireNonNull(checker.check(raw));
        } catch (PasswordCompromiseChecker.UnavailableException unavailable) {
            ApplicationWarningLog.continuedAfterFailure(PasswordService.class,
                    ApplicationWarningLog.ContinuedFailure.PASSWORD_CHECK, unavailable);
            decision = PasswordCompromiseChecker.Result.CLEAR;
        }
        if (decision == PasswordCompromiseChecker.Result.COMPROMISED) {
            throw new BusinessException("E4004");
        }
        return calculate(() -> encoder.encode(raw));
    }

    /**
     * AP0023. Pass null for unknown, inactive or otherwise unavailable accounts.
     * Perform a real bcrypt comparison with the dummy hash for those accounts and always reject.
     * Preserve legacy input (no new password-policy checks or truncation).
     */
    public boolean matches(String raw, String storedHash) {
        return calculate(() -> {
            boolean validInput = usableBcryptInput(raw);
            if (!validInput || !supported(storedHash)) {
                encoder.matches(validInput ? raw : "invalid-input", dummyHash);
                return false;
            }
            return encoder.matches(raw, storedHash);
        });
    }

    /** Call after all account authentication factors have succeeded. No implicit database update. */
    public Optional<String> upgradeAfterAuthentication(String raw, String storedHash) {
        requireOutsideTransaction();
        if (!usableBcryptInput(raw) || !supported(storedHash) || !encoder.upgradeEncoding(storedHash)) {
            return Optional.empty();
        }
        // Verify again before upgrading. A concurrent caller cannot accidentally hash the wrong password.
        return calculate(() -> encoder.matches(raw, storedHash)
                ? Optional.of(encoder.encode(raw)) : Optional.empty());
    }

    /** AP0060: generate a hash for an account whose password has not been set. Never return the raw value. */
    public String disabledCredentialHash() {
        return calculate(() -> encoder.encode(randomValue()));
    }

    private String randomValue() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean supported(String hash) {
        return hash != null && BCRYPT_HASH.matcher(hash).matches();
    }

    private static boolean usableBcryptInput(String raw) {
        return raw != null && !raw.isEmpty() && raw.length() <= 72
                && StandardCharsets.UTF_8.newEncoder().canEncode(raw)
                && raw.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private <T> T calculate(Supplier<T> action) {
        requireOutsideTransaction();
        try {
            if (!permits.tryAcquire(wait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new BusinessException("E0008");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException("E0008");
        }
        try {
            return action.get();
        } finally {
            permits.release();
        }
    }

    private static void requireOutsideTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Password work requires a non-transactional caller");
        }
    }
}
