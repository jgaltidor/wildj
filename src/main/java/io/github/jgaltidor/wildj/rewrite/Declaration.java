package io.github.jgaltidor.wildj.rewrite;

import java.nio.file.Path;

import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.SourcePosition;

/**
 * A declaration whose type contains a parameterized type (VarJ's
 * {@code isPDecl}): a field, a method's return type, a parameter, or a local
 * variable, with VarJ's ID for it ({@code Details.jrag}):
 *
 * <pre>
 * field:           pkg.Type#name
 * method return:   pkg.Type#m(erased param types)#return
 * parameter:       pkg.Type#m(erased param types)#param&lt;i&gt;   (constructors: #&lt;init&gt;(...))
 * local variable:  pkg.Type#m(...)#local:name@line
 * </pre>
 *
 * @param id     VarJ's ID; IDs can repeat (members of anonymous classes)
 * @param node   its node in the influence graph (a key, unique)
 * @param type   the declared type
 * @param file   the source file, as given in the request
 * @param offset where the type's text starts in the file
 * @param length the length of the type's text
 * @param name   the variable's name, or null for a method's return type
 * @param nameOffset where the name starts in the file, or -1 for a return type
 */
public record Declaration(String id, String node, TypeTemplate type, Path file, int offset, int length,
        String name, int nameOffset) {

    /** This declaration with another type template. */
    public Declaration withType(TypeTemplate type) {
        return new Declaration(id, node, type, file, offset, length, name, nameOffset);
    }

    /**
     * Whether a position selects this declaration: it's in the type's text or
     * the name, either one's end included ({@link DeclarationFilter}).
     */
    public boolean isAt(SourcePosition at) {
        return at.isIn(file) && (within(at.offset(), offset, length)
                || name != null && within(at.offset(), nameOffset, name.length()));
    }

    private static boolean within(int position, int start, int length) {
        return start <= position && position <= start + length;
    }
}
