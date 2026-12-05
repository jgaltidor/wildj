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
 * <p>A declaration is rewritten if no {@code exclude} name selects it and
 * either {@code only} is empty or one of its names does.
 */
public record DeclarationFilter(List<String> only, List<String> exclude) {

    public DeclarationFilter {
        only = List.copyOf(only);
        exclude = List.copyOf(exclude);
    }

    /** Rewrites everything. */
    public static final DeclarationFilter ALL = new DeclarationFilter(List.of(), List.of());

    /** Whether to rewrite the declaration with this qualified name. */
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
