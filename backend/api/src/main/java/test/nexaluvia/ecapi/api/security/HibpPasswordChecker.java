package test.nexaluvia.ecapi.api.security;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import test.nexaluvia.ecapi.core.client.PasswordCompromiseChecker;
import test.nexaluvia.ecapi.core.exception.BusinessException;

/** Explicit opt-in only after the external service is approved. Not an auto-configured bean. */
public final class HibpPasswordChecker implements PasswordCompromiseChecker {
    private static final Pattern RANGE_ENTRY = Pattern.compile("([A-Fa-f0-9]{35}):([0-9]+)");
    private final RestClient client;
    private final Semaphore permits;
    private final Duration wait;

    /** Create only in the approved API runtime configuration; construction sends no traffic. */
    public static HibpPasswordChecker approvedClient() {
        var http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(1))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(1));
        var client = RestClient.builder().baseUrl("https://api.pwnedpasswords.com")
                .requestFactory(factory).build();
        return new HibpPasswordChecker(client, new Semaphore(2), Duration.ofMillis(500));
    }

    HibpPasswordChecker(RestClient client, Semaphore permits, Duration wait) {
        this.client = Objects.requireNonNull(client);
        this.permits = Objects.requireNonNull(permits);
        this.wait = Objects.requireNonNull(wait);
    }

    @Override
    public Result check(String rawPassword) {
        Objects.requireNonNull(rawPassword);
        try {
            if (!permits.tryAcquire(wait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new UnavailableException();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BusinessException("E0008");
        }
        try {
            String hash = sha1(rawPassword);
            // Spring Security 7.1's built-in checker logs HTTP exceptions and returns false.
            // Use RestClient directly to distinguish a clear result from an unavailable service.
            String response = client.get().uri("/range/{prefix}", hash.substring(0, 5))
                    .header("Add-Padding", "true").retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (request, result) -> {
                        throw new UnavailableException();
                    }).body(String.class);
            return matchSuffix(response, hash.substring(5));
        } catch (RestClientException communicationFailure) {
            // Never propagate HTTP response bodies, URI or original password into application logs.
            throw new UnavailableException();
        } finally {
            permits.release();
        }
    }

    private static Result matchSuffix(String body, String suffix) {
        if (body == null || body.isBlank()) throw new UnavailableException();
        boolean compromised = false;
        for (String line : body.lines().toList()) {
            var entry = RANGE_ENTRY.matcher(line);
            if (!entry.matches()) throw new UnavailableException();
            // Padding entries carry a count of zero and do not represent known leaked passwords.
            if (entry.group(1).equalsIgnoreCase(suffix) && entry.group(2).chars().anyMatch(c -> c != '0')) {
                compromised = true;
            }
        }
        return compromised ? Result.COMPROMISED : Result.CLEAR;
    }

    private static String sha1(String rawPassword) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                    .digest(rawPassword.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-1 unavailable");
        }
    }
}
