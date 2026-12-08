package io.github.jgaltidor.wildj.api;

import java.nio.file.Path;

/**
 * A declaration {@link AnalysisOptions#at()} selects: a field, a parameter, a
 * local variable or a method's return type whose type contains a
 * parameterized type.
 *
 * @param file             the source file
 * @param offset           where its type's text starts, as {@link Edit} counts
 * @param length           the length of its type's text
 * @param id               VarJ's ID for it ({@code pkg.Type#m(java.util.List)#param0},
 *                         {@code pkg.Type#m(...)#return}, {@code pkg.Type#field},
 *                         {@code pkg.Type#m(...)#local:name@line})
 * @param name             the variable's name, or null for a return type
 * @param whyNotRewritable why it can't be generalized, or null if it can
 *                         (though it may already be as general as it can be:
 *                         then there are no edits)
 */
public record SelectedDeclaration(Path file, int offset, int length, String id, String name,
        String whyNotRewritable) {

    /** Whether it can be generalized, with every declaration its value flows to. */
    public boolean rewritable() {
        return whyNotRewritable == null;
    }
}
