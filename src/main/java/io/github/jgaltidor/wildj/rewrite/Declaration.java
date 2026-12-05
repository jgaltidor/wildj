package io.github.jgaltidor.wildj.rewrite;

import java.nio.file.Path;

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
 */
public record Declaration(String id, String node, TypeTemplate type, Path file, int offset, int length) {
}
