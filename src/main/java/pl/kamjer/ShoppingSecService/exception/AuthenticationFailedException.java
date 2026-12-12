package pl.kamjer.ShoppingSecService.exception;

/**
 * Thrown for authentication failures (invalid credentials, invalid/expired token).
 * Always carries a generic message so it does not reveal whether a user account exists.
 */
public class AuthenticationFailedException extends RuntimeException {

    public AuthenticationFailedException(String message) {
        super(message);
    }
}
