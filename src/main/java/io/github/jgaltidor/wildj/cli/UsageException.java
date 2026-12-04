package io.github.jgaltidor.wildj.cli;

/** A command-line mistake: wildj prints the message and exits with status 2. */
final class UsageException extends Exception {

    private static final long serialVersionUID = 1L;

    UsageException(String message) {
        super(message);
    }
}
