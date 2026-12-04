package io.github.jgaltidor.wildj.api;

/** A request whose settings can't work, with a message for the user. */
public class InvalidRequestException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvalidRequestException(String message) {
        super(message);
    }
}
