package io.github.jgaltidor.wildj.cli;

import java.io.PrintStream;

/** A wildj command, with its options as JCommander fields. */
interface Command {

    /** Whether --help was given. */
    boolean help();

    /** Runs the command and returns its exit status. */
    int run(PrintStream out, PrintStream err) throws UsageException;
}
