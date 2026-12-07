package io.github.jgaltidor.wildj.jdt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jdt.core.dom.ITypeBinding;

/**
 * The source types that are subtypes of a type, found by walking each source
 * type's supertypes once. Finding a method's overriding methods and its
 * overloads in subtypes asks this for every method; walking every source
 * type's supertypes for each method took most of the analysis's time on
 * Guava (about 15 s of 16).
 */
final class SourceSubtypes {

    /** Erasure key → the source types whose supertypes (themselves included) have that erasure, in order. */
    private final Map<String, List<ITypeBinding>> byErasure = new HashMap<>();
    private final int size;

    /** Indexes {@code sourceTypes}, which must not change while this is used. */
    SourceSubtypes(List<ITypeBinding> sourceTypes) {
        size = sourceTypes.size();
        for (ITypeBinding t : sourceTypes) {
            for (String key : erasureKeys(t)) {
                byErasure.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
            }
        }
    }

    /** Whether this indexes a list of {@code n} source types: the list grows only while units are scanned. */
    boolean indexes(int n) {
        return size == n;
    }

    /**
     * The source types (in the order given) that are subtypes of
     * {@code erasure}, an erased type, including any source type whose erasure
     * it is.
     */
    List<ITypeBinding> of(ITypeBinding erasure) {
        return byErasure.getOrDefault(erasure.getKey(), List.of());
    }

    /** The keys of the erasures of t and all its supertypes. */
    private static Set<String> erasureKeys(ITypeBinding t) {
        Deque<ITypeBinding> types = new ArrayDeque<>();
        types.add(t);
        Set<String> seen = new HashSet<>();
        while (!types.isEmpty()) {
            ITypeBinding x = types.pop().getErasure();
            if (!seen.add(x.getKey())) {
                continue;
            }
            if (x.getSuperclass() != null) {
                types.add(x.getSuperclass());
            }
            for (ITypeBinding i : x.getInterfaces()) {
                types.add(i);
            }
        }
        return seen;
    }
}
