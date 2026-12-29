package test.nexaluvia.ecapi.api.security;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.web.authentication.password.HaveIBeenPwnedRestApiPasswordChecker;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import test.nexaluvia.ecapi.core.client.PasswordCompromiseChecker;
import test.nexaluvia.ecapi.core.exception.BusinessException;

/** Explicit opt-in only after the external service is approved. Not an auto-configured bean. */
public final class HibpPasswordChecker implements PasswordCompromiseChecker {
    private final HaveIBeenPwnedRestApiPasswordChecker delegate;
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
        this.delegate = new HaveIBeenPwnedRestApiPasswordChecker();
        this.delegate.setRestClient(Objects.requireNonNull(client));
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
            // Spring Security's range-query protocol sends only the five-character SHA-1 prefix.
            return delegate.check(rawPassword).isCompromised() ? Result.COMPROMISED : Result.CLEAR;
        } catch (RestClientException communicationFailure) {
            // Never propagate HTTP response bodies, URI or original password into application logs.
            throw new UnavailableException();
        } finally {
            permits.release();
        }
    }
}
