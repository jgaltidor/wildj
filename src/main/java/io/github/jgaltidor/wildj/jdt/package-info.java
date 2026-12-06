/**
 * The analysis on Eclipse JDT. Of this package, only
 * {@link io.github.jgaltidor.wildj.jdt.JdtAnalyzer}, the
 * {@link io.github.jgaltidor.wildj.api.Analyzer}, and
 * {@link io.github.jgaltidor.wildj.jdt.JdtSources} are meant for callers;
 * the other public members and classes are for wildj's tests and may change
 * or go away.
 *
 * <p>The sources are read in one of two ways: from an
 * {@link io.github.jgaltidor.wildj.api.AnalysisRequest}'s files, with JDT's
 * {@code ASTParser} in standalone mode (no Eclipse workspace), or from
 * {@link io.github.jgaltidor.wildj.jdt.JdtSources}, which an IDE implements
 * with its own parser and compilation units.
 */
package io.github.jgaltidor.wildj.jdt;
