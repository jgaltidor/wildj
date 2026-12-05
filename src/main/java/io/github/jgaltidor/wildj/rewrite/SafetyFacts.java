package io.github.jgaltidor.wildj.rewrite;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The facts about the program that the rewrite check needs beyond the
 * influence graph, collected from JDT's AST while bindings are live
 * ({@code jdt/InfluenceEdges}) and read once the variances are solved. Each
 * set holds influence-graph node keys of source declarations. No JDT here.
 *
 * <ul>
 * <li>{@link #conditionalBranch}: the declarations whose types determine the
 * type of a branch of a conditional expression (VarJ's unsafe rewrite 2,
 * {@code ConditionalBranches.jrag});</li>
 * <li>{@link #unresolvedCall}: the declarations whose types determine the type
 * of an argument or the receiver of a call that couldn't be resolved
 * ({@code UnresolvedCalls.jrag});</li>
 * <li>{@link #fixed}: the declarations whose type a rule keeps as declared:
 * an instance method's return or parameter whose type is a type variable
 * (overriding), a varargs parameter, and the parameters of a method or
 * constructor that a competing overload doesn't beat (unsafe rewrites 3 and
 * 5, {@code Overloads.jrag}). {@link #reason} says why.</li>
 * </ul>
 */
public final class SafetyFacts {

    private final Set<String> conditionalBranch = new LinkedHashSet<>();
    private final Set<String> unresolvedCall = new LinkedHashSet<>();
    private final java.util.Map<String, String> fixed = new java.util.LinkedHashMap<>();

    public void addConditionalBranch(String node) {
        conditionalBranch.add(node);
    }

    public void addUnresolvedCall(String node) {
        unresolvedCall.add(node);
    }

    /** Keeps a declaration's type; the first reason given is kept. */
    public void addFixed(String node, String reason) {
        fixed.putIfAbsent(node, reason);
    }

    public Set<String> conditionalBranch() {
        return Collections.unmodifiableSet(conditionalBranch);
    }

    public Set<String> unresolvedCall() {
        return Collections.unmodifiableSet(unresolvedCall);
    }

    public Set<String> fixed() {
        return Collections.unmodifiableSet(fixed.keySet());
    }

    /**
     * Why a node fails the rewrite check's program facts, or null if it
     * doesn't.
     */
    public String reason(String node) {
        String r = fixed.get(node);
        if (r != null) {
            return r;
        }
        if (conditionalBranch.contains(node)) {
            return "its type determines the type of a conditional expression's branch";
        }
        if (unresolvedCall.contains(node)) {
            return "its type determines an argument or the receiver of a call that couldn't be resolved";
        }
        return null;
    }
}
