/**
 * wildj's API: infer the variance of Java type parameters, and the edits that
 * add or generalize use-site wildcards ({@code ? extends}, {@code ? super}) so
 * declarations become more general without breaking compilation.
 *
 * <p>Build an {@link io.github.jgaltidor.wildj.api.AnalysisRequest} (the
 * source files, their classpath and class library, the source level and the
 * {@link io.github.jgaltidor.wildj.api.AnalysisOptions}) and pass it to an
 * {@link io.github.jgaltidor.wildj.api.Analyzer}, whose implementation is
 * {@code io.github.jgaltidor.wildj.jdt.JdtAnalyzer}. An IDE, which parses its
 * own compilation units, passes them through
 * {@code io.github.jgaltidor.wildj.jdt.JdtSources} instead, with the same
 * options. A {@link io.github.jgaltidor.wildj.api.Progress} reports progress
 * and can cancel an analysis. Results are data: an
 * {@link io.github.jgaltidor.wildj.api.Edit} per rewrite (file, offset, length,
 * replacement and an explanation), and the compile errors seen as
 * {@link io.github.jgaltidor.wildj.api.Problem}s. The analyzer never writes
 * files; applying the edits is the caller's job.
 *
 * <p>The options can limit the rewrites to some declarations, by name
 * ({@link io.github.jgaltidor.wildj.api.DeclarationFilter}) or by the
 * position of one ({@link io.github.jgaltidor.wildj.api.SourcePosition}, as
 * an editor's caret gives it): the declarations selected, with those their
 * values flow to. The result then lists the
 * {@link io.github.jgaltidor.wildj.api.SelectedDeclaration}s, with the reason
 * one can't be generalized.
 *
 * <p>This package doesn't depend on JDT. It follows Semantic Versioning: from
 * 1.0.0, an incompatible change comes only with a new major version.
 */
package io.github.jgaltidor.wildj.api;
