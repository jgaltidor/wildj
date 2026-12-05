package io.github.jgaltidor.wildj.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.jgaltidor.wildj.variance.VExpr.DVar;

/**
 * What the stats need from the sources besides the analysis results,
 * collected by the frontend while it parses: the types the stats count, and
 * for each declaration the type it's counted in and its type's structure. No
 * JDT here.
 */
public final class StatsFacts {

    /**
     * A type the stats count: a top-level type or a member of one, at any
     * depth (VarJ's {@code ProgramQuery.getTypes}); not local or anonymous.
     *
     * @param name       its name, as in VarJ's IDs
     * @param isInterface whether it's an interface or an annotation type
     *                    (enums count as classes)
     * @param parameters its type parameters (empty if it isn't generic)
     */
    public record CountedType(String name, boolean isInterface, List<DVar> parameters) {
        public CountedType {
            parameters = List.copyOf(parameters);
        }
    }

    /**
     * A declaration with a parameterized type.
     *
     * @param countedIn       the counted type it's counted in
     * @param shape           its declared type's structure
     * @param methodParameter whether it's a method's parameter (not a
     *                        constructor's): only those count for
     *                        {@code totalOverSpecified} and {@code totalArgActuals}
     */
    public record Decl(String countedIn, TypeShape shape, boolean methodParameter) {
    }

    private final List<CountedType> types = new ArrayList<>();
    private final Map<String, Decl> decls = new HashMap<>();
    private final Map<String, List<TypeShape>> methodTypeParameterBounds = new HashMap<>();

    public void addType(CountedType type) {
        types.add(type);
    }

    /** @param node the declaration's influence-graph node key */
    public void addDecl(String node, Decl decl) {
        decls.put(node, decl);
    }

    /** A bound of a generic method's type parameter, counted in the type {@code countedIn}. */
    public void addMethodTypeParameterBound(String countedIn, TypeShape bound) {
        methodTypeParameterBounds.computeIfAbsent(countedIn, k -> new ArrayList<>()).add(bound);
    }

    public List<CountedType> types() {
        return types;
    }

    public Decl decl(String node) {
        return decls.get(node);
    }

    public List<TypeShape> methodTypeParameterBounds(String countedIn) {
        return methodTypeParameterBounds.getOrDefault(countedIn, List.of());
    }
}
