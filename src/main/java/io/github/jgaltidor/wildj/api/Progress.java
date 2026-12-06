package io.github.jgaltidor.wildj.api;

/**
 * Where an analysis is, and whether to stop it. An IDE adapts its progress
 * monitor (Eclipse's {@code IProgressMonitor}) to it; every method has a
 * default that does nothing, so {@link #NONE} reports nothing and never
 * cancels.
 *
 * <p>An analysis calls {@link #begin} once, with the total work: one unit per
 * compilation unit, and a few for the steps after them (building the
 * constraints, solving, the rewrites). It calls {@link #worked} as it goes, and
 * checks {@link #isCanceled} after each compilation unit and between steps; if
 * it returns true, the analysis throws {@link AnalysisCanceledException}.
 * These calls come from the thread that runs the analysis.
 */
public interface Progress {

    /** No progress, never canceled. */
    Progress NONE = new Progress() {
    };

    /** The analysis starts: {@code totalWork} units of work in all. */
    default void begin(String task, int totalWork) {
    }

    /** What the analysis does now, such as the compilation unit it reads. */
    default void subTask(String name) {
    }

    /** {@code work} more units are done. */
    default void worked(int work) {
    }

    /** Whether to stop the analysis. */
    default boolean isCanceled() {
        return false;
    }
}
