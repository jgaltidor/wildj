/**
 * The analysis on Eclipse JDT. Of this package, only
 * {@link io.github.jgaltidor.wildj.jdt.JdtAnalyzer}, the
 * {@link io.github.jgaltidor.wildj.api.Analyzer}, is meant for callers; its
 * other public members and classes are for wildj's tests and may change or go
 * away.
 *
 * <p>JDT is used in standalone mode: {@code ASTParser} with bindings over the
 * request's files, with no Eclipse workspace.
 */
package io.github.jgaltidor.wildj.jdt;
