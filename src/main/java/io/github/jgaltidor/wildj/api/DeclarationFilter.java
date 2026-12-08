package io.github.jgaltidor.wildj.api;

import java.util.List;

/**
 * Which declarations to rewrite. A name selects the package, type or member it
 * names and everything declared in it: {@code com.example} selects the package
 * and its subpackages, {@code com.example.Box} the class Box, its members and
 * its nested types, and {@code com.example.Box.get} the methods named get (all
 * overloads) and a field named get. Nested types are separated by dots, as in
 * {@code java.util.Map.Entry}.
 *
 * <p>A position ({@code at}) selects the one declaration whose type's text or
 * variable name contains it (the end of the name included, where a caret
 * after it is): a field, a parameter, a local variable, or a method's return
 * type. Variables declared together ({@code List<T> a, b}) share their type's
 * text, so a position in it selects all of them. A position that is in no
 * such declaration selects nothing.
 *
 * <p>A selected declaration is rewritten, with every declaration its value
 * flows to, if none of them is excluded (or kept fixed for another reason).
 * With neither {@code only} nor {@code at}, every declaration is a candidate.
 */
public record DeclarationFilter(List<String> only, List<String> exclude, SourcePosition at) {

    public DeclarationFilter {
        only = List.copyOf(only);
        exclude = List.copyOf(exclude);
    }

    /** A selection by names only. */
    public DeclarationFilter(List<String> only, List<String> exclude) {
        this(only, exclude, null);
    }

    /** Rewrites everything. */
    public static final DeclarationFilter ALL = new DeclarationFilter(List.of(), List.of());

    /** Whether every declaration is a candidate: neither {@code only} nor {@code at} is given. */
    public boolean selectsAll() {
        return only.isEmpty() && at == null;
    }

    /**
     * Whether the names select the declaration with this qualified name: no
     * {@code exclude} name does, and {@code only} is empty or one of its names
     * does. ({@code at} is matched against the declaration's text, by the
     * analysis.)
     */
    public boolean includes(String qualifiedName) {
        if (exclude.stream().anyMatch(name -> selects(name, qualifiedName))) {
            return false;
        }
        return only.isEmpty() || only.stream().anyMatch(name -> selects(name, qualifiedName));
    }

    /** Whether an {@code exclude} name selects the declaration with this qualified name. */
    public boolean excludes(String qualifiedName) {
        return exclude.stream().anyMatch(name -> selects(name, qualifiedName));
    }

    private static boolean selects(String name, String qualifiedName) {
        return qualifiedName.equals(name) || qualifiedName.startsWith(name + ".");
    }
}
