package test.nexaluvia.ecapi.api.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.Semaphore;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import test.nexaluvia.ecapi.core.client.PasswordCompromiseChecker;

class HibpPasswordCheckerTest {
    private static final String FIXTURE = "FixtureSynthetic42";

    @Test
    void rangeProtocolSendsOnlySha1PrefixAndRecognizesCompromisedSuffix() throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                .digest(FIXTURE.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> {
            assertEquals(HttpMethod.GET, request.getMethod());
            assertEquals("https", request.getURI().getScheme());
            assertEquals("/range/" + hash.substring(0, 5), request.getURI().getPath());
            assertNull(request.getURI().getQuery());
            assertEquals("true", request.getHeaders().getFirst("Add-Padding"));
        }).andRespond(withSuccess(hash.substring(5) + ":24\r\n", MediaType.TEXT_PLAIN));
        var checker = new HibpPasswordChecker(builder.build(), new Semaphore(2), Duration.ZERO);
        assertEquals(PasswordCompromiseChecker.Result.COMPROMISED, checker.check(FIXTURE));
        server.verify();
    }

    @Test
    void nonmatchingSuffixIsClear() throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                .digest(FIXTURE.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
        String suffix = "0".repeat(35);
        if (hash.substring(5).equals(suffix)) suffix = "1".repeat(35);
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> assertEquals("/range/" + hash.substring(0, 5), request.getURI().getPath()))
                .andRespond(withSuccess(suffix + ":1\r\n", MediaType.TEXT_PLAIN));
        var checker = new HibpPasswordChecker(builder.build(), new Semaphore(2), Duration.ZERO);
        assertEquals(PasswordCompromiseChecker.Result.CLEAR, checker.check(FIXTURE));
        server.verify();
    }

    @Test
    void httpFailureProducesSanitizedUnavailableAndReleasesPermit() {
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> assertEquals(HttpMethod.GET, request.getMethod()))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).body("fixture-secret"));
        var permits = new Semaphore(1);
        var checker = new HibpPasswordChecker(builder.build(), permits, Duration.ZERO);
        var failure = assertThrows(PasswordCompromiseChecker.UnavailableException.class,
                () -> checker.check(FIXTURE));
        assertNull(failure.getCause());
        assertEquals("Password check unavailable", failure.getMessage());
        assertEquals(1, permits.availablePermits());
        server.verify();
    }

    @Test
    void paddingEntryWithZeroCountIsClear() throws Exception {
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                .digest(FIXTURE.getBytes(StandardCharsets.UTF_8))).toUpperCase(Locale.ROOT);
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> assertEquals(HttpMethod.GET, request.getMethod()))
                .andRespond(withSuccess(hash.substring(5) + ":0\r\n", MediaType.TEXT_PLAIN));
        var checker = new HibpPasswordChecker(builder.build(), new Semaphore(2), Duration.ZERO);
        assertEquals(PasswordCompromiseChecker.Result.CLEAR, checker.check(FIXTURE));
        server.verify();
    }

    @Test
    void malformedResponseIsUnavailable() {
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(request -> assertEquals(HttpMethod.GET, request.getMethod()))
                .andRespond(withSuccess("invalid-range-response", MediaType.TEXT_PLAIN));
        var checker = new HibpPasswordChecker(builder.build(), new Semaphore(2), Duration.ZERO);
        assertThrows(PasswordCompromiseChecker.UnavailableException.class, () -> checker.check(FIXTURE));
        server.verify();
    }

    @Test
    void saturatedPartnerDoesNotSendRequest() {
        var builder = RestClient.builder().baseUrl("https://api.pwnedpasswords.com");
        var server = MockRestServiceServer.bindTo(builder).build();
        var checker = new HibpPasswordChecker(builder.build(), new Semaphore(0), Duration.ZERO);
        assertThrows(PasswordCompromiseChecker.UnavailableException.class, () -> checker.check(FIXTURE));
        server.verify();
    }
}
