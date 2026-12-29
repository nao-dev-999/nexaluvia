package test.nexaluvia.ecapi.core.client;

/** Check a new password without disclosing the original value to an external provider. */
@FunctionalInterface
public interface PasswordCompromiseChecker {
    enum Result { CLEAR, COMPROMISED }

    Result check(String rawPassword) throws UnavailableException;

    /** Fixed exception: do not retain URLs, response bodies, hash values or provider messages. */
    final class UnavailableException extends RuntimeException {
        public UnavailableException() {
            super("Password check unavailable");
        }
    }
}
