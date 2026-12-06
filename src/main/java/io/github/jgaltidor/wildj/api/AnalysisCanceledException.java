package io.github.jgaltidor.wildj.api;

/** Thrown when an analysis stops because its {@link Progress} was canceled. */
public class AnalysisCanceledException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public AnalysisCanceledException() {
        super("the analysis was canceled");
    }
}
