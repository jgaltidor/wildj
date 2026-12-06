/**
 * wildj's API: infer the variance of Java type parameters, and the edits that
 * add or generalize use-site wildcards ({@code ? extends}, {@code ? super}) so
 * declarations become more general without breaking compilation.
 *
 * <p>Build an {@link io.github.jgaltidor.wildj.api.AnalysisRequest} (the
 * sources, their classpath and class library, the source level and the
 * analysis settings) and pass it to an
 * {@link io.github.jgaltidor.wildj.api.Analyzer}, whose implementation is
 * {@code io.github.jgaltidor.wildj.jdt.JdtAnalyzer}. Results are data: an
 * {@link io.github.jgaltidor.wildj.api.Edit} per rewrite (file, offset, length,
 * replacement and an explanation), and the compile errors seen as
 * {@link io.github.jgaltidor.wildj.api.Problem}s. The analyzer never writes
 * files; applying the edits is the caller's job.
 *
 * <p>This package doesn't depend on JDT. wildj is at version 0.x: this API will
 * change, first to take JDT compilation units that already have bindings (for
 * IDEs), with cancellation and progress.
 */
package io.github.jgaltidor.wildj.api;
