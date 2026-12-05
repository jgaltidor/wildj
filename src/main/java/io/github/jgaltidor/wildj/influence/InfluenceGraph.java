package io.github.jgaltidor.wildj.influence;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.variance.VExpr.DVar;
import io.github.jgaltidor.wildj.variance.VExpr.UVar;
import io.github.jgaltidor.wildj.variance.VExpr.Var;

/**
 * The type-influence graph (VarJ's {@code InfluenceAnalysis.jrag} and
 * {@code Reachability.jrag}): which declarations must change together when
 * one of them gets a more general type. Built from JDT's AST while bindings
 * are live ({@code jdt/InfluenceEdges}), then evaluated once the variances are
 * solved. No JDT here.
 *
 * <p>A node is a method's return type, a parameter, a field or a local
 * variable, from the sources or the class library. An edge from n to m means
 * a value of n's type flows to m (VarJ's {@code succ()}). Most edges hold only
 * between nodes whose type could take a wildcard ({@link #isUseful}); the
 * builder records each candidate edge with its condition.
 */
public final class InfluenceGraph {

    /** What a node is. */
    public enum Kind { RETURN, PARAMETER, FIELD, LOCAL }

    /** When a candidate edge is in the graph. */
    public enum Condition {
        /** Always: overridden methods, and the parameters of related methods. */
        ALWAYS,
        /** If both ends are useful: a value flowing to a destination; an override's contribution. */
        BOTH_USEFUL,
        /**
         * If the source is useful and the target's type could take a wildcard:
         * a call or field write through a qualifier ({@code q.m(...)}, {@code q.f = ...}).
         */
        FROM_USEFUL_TO_PROMOTABLE,
        /**
         * Always: between variables or fields declared together
         * ({@code List<T> a, b;}), in both directions. They share one written
         * type, so they change together or not at all (VarJ's unsafe rewrite 8).
         */
        DECLARED_TOGETHER
    }

    /**
     * A top-level type argument: the generic type's parameter, the use-site
     * variance written, and for a method parameter's type argument with
     * {@code --bodies}, its use-site variable (else null).
     */
    public record UseSite(DVar var, Variance written, UVar uvar) {

        public UseSite(DVar var, Variance written) {
            this(var, written, null);
        }

        /** VarJ's {@code inferredUseSite} (see {@code TypeTemplate.Argument.inferred}). */
        public Variance inferred(Function<? super Var, Variance> variances) {
            Variance v = variances.apply(var).join(written);
            return uvar == null ? v : v.join(variances.apply(uvar));
        }
    }

    /**
     * A node and the facts about its declared type that decide whether it's
     * useful.
     *
     * @param key           identity (from JDT's binding keys)
     * @param id            VarJ's ID ({@code Details.jrag}); a class-library node gets {@code binary:}
     * @param fromSource    declared in the sources
     * @param array         the type is an array
     * @param typeVariable  the type (or its array element) is a type variable
     * @param parameterized the type (or its array element) is parameterized
     * @param raw           the type (or its array element) is a raw generic type
     * @param args          the type arguments of the type (or its element); for a raw
     *                      type, the generic type's parameters, written invariant
     */
    public record Node(String key, String id, Kind kind, boolean fromSource, boolean array, boolean typeVariable,
            boolean parameterized, boolean raw, List<UseSite> args) {

        public Node {
            args = List.copyOf(args);
        }
    }

    /** A candidate edge. */
    public record Edge(String from, String to, Condition condition) {
    }

    private final Map<String, Node> nodes = new LinkedHashMap<>();
    private final Set<Edge> edges = new LinkedHashSet<>();

    /** Adds a node; a node already there is kept. */
    public void addNode(Node node) {
        nodes.putIfAbsent(node.key(), node);
    }

    public boolean hasNode(String key) {
        return nodes.containsKey(key);
    }

    public void addEdge(String from, String to, Condition condition) {
        if (from != null && to != null) {
            edges.add(new Edge(from, to, condition));
        }
    }

    public Map<String, Node> nodes() {
        return Collections.unmodifiableMap(nodes);
    }

    /** The candidate edges, whether or not their conditions hold. */
    public Set<Edge> edges() {
        return Collections.unmodifiableSet(edges);
    }

    /**
     * VarJ's {@code mayPromoteWildcard}: whether some type argument could get
     * a more general use-site variance. For a source node, from its declared
     * type (written {@code ?} arguments can't change; never for a raw type);
     * for a class-library
     * node, whether its generic type is variant ({@code isVariantType}; never
     * for arrays).
     */
    public static boolean mayPromoteWildcard(Node n, Function<? super Var, Variance> variances) {
        if (!n.parameterized() && !n.raw()) {
            return false;
        }
        if (!n.fromSource()) {
            return !n.array() && n.args().stream().anyMatch(a -> variances.apply(a.var()) != Variance.INVARIANT);
        }
        if (n.raw()) {
            return false; // ExtendJ's raw types have no type arguments to promote
        }
        for (UseSite a : n.args()) {
            if (a.written() == Variance.BIVARIANT) {
                continue;
            }
            Variance inferred = a.inferred(variances);
            if (inferred != a.written() && a.written().isAtMost(inferred)) {
                return true;
            }
        }
        return false;
    }

    /**
     * VarJ's {@code isUseful}: whether a node's type could change, so that
     * edges into and out of it matter. A return type or parameter whose type
     * involves a generic type is useful unless it's parameterized (not raw,
     * not an array) and can't take a wildcard; a field or local is useful if
     * its type can take a wildcard.
     */
    public static boolean isUseful(Node n, Function<? super Var, Variance> variances) {
        return switch (n.kind()) {
            case RETURN, PARAMETER -> {
                boolean involvesGeneric = n.parameterized() || n.raw() || n.typeVariable();
                if (!involvesGeneric) {
                    yield false;
                }
                yield n.parameterized() && !n.array() ? mayPromoteWildcard(n, variances) : true;
            }
            case FIELD, LOCAL -> mayPromoteWildcard(n, variances);
        };
    }

    /** The graph for a solution: useful nodes, the edges, and what each node reaches. */
    public Evaluated evaluate(Function<? super Var, Variance> variances) {
        Map<String, Boolean> useful = new HashMap<>();
        Map<String, Boolean> promotable = new HashMap<>();
        for (Node n : nodes.values()) {
            useful.put(n.key(), isUseful(n, variances));
            promotable.put(n.key(), mayPromoteWildcard(n, variances));
        }
        Map<String, Set<String>> succ = new LinkedHashMap<>();
        for (Edge e : edges) {
            boolean holds = switch (e.condition()) {
                case ALWAYS, DECLARED_TOGETHER -> true;
                case BOTH_USEFUL -> useful.getOrDefault(e.from(), false) && useful.getOrDefault(e.to(), false);
                case FROM_USEFUL_TO_PROMOTABLE -> useful.getOrDefault(e.from(), false)
                        && promotable.getOrDefault(e.to(), false);
            };
            if (holds) {
                succ.computeIfAbsent(e.from(), k -> new LinkedHashSet<>()).add(e.to());
            }
        }
        return new Evaluated(useful, succ);
    }

    /** The edges that hold for a solution, and the closure. */
    public final class Evaluated {
        private final Map<String, Boolean> useful;
        private final Map<String, Set<String>> succ;
        private final Map<String, Set<String>> reachable = new HashMap<>();

        Evaluated(Map<String, Boolean> useful, Map<String, Set<String>> succ) {
            this.useful = useful;
            this.succ = succ;
        }

        public boolean isUseful(String key) {
            return useful.getOrDefault(key, false);
        }

        public Node node(String key) {
            return nodes.get(key);
        }

        public Set<String> successors(String key) {
            return succ.getOrDefault(key, Set.of());
        }

        /**
         * The nodes reachable from a node through one or more edges (so the
         * node itself only if it's on a cycle), as VarJ's
         * {@code reachableINodes}.
         */
        public Set<String> reachable(String key) {
            Set<String> r = reachable.get(key);
            if (r == null) {
                computeReachability(key);
                r = reachable.get(key);
            }
            return r;
        }

        /** Tarjan's algorithm, iteratively; each component's closure is shared by its members. */
        private void computeReachability(String root) {
            Map<String, Integer> index = new HashMap<>();
            Map<String, Integer> low = new HashMap<>();
            Set<String> onStack = new java.util.HashSet<>();
            Deque<String> stack = new ArrayDeque<>();
            Deque<String> path = new ArrayDeque<>();
            Deque<Iterator<String>> pending = new ArrayDeque<>();
            int next = 0;
            index.put(root, next);
            low.put(root, next);
            next++;
            stack.push(root);
            onStack.add(root);
            path.push(root);
            pending.push(successors(root).iterator());
            while (!path.isEmpty()) {
                String v = path.peek();
                Iterator<String> it = pending.peek();
                if (it.hasNext()) {
                    String w = it.next();
                    if (reachable.containsKey(w)) {
                        continue;
                    }
                    if (!index.containsKey(w)) {
                        index.put(w, next);
                        low.put(w, next);
                        next++;
                        stack.push(w);
                        onStack.add(w);
                        path.push(w);
                        pending.push(successors(w).iterator());
                    } else if (onStack.contains(w)) {
                        low.put(v, Math.min(low.get(v), index.get(w)));
                    }
                    continue;
                }
                path.pop();
                pending.pop();
                if (!path.isEmpty()) {
                    String parent = path.peek();
                    low.put(parent, Math.min(low.get(parent), low.get(v)));
                }
                if (low.get(v).equals(index.get(v))) {
                    List<String> members = new ArrayList<>();
                    String w;
                    do {
                        w = stack.pop();
                        onStack.remove(w);
                        members.add(w);
                    } while (!w.equals(v));
                    Set<String> memberSet = new java.util.HashSet<>(members);
                    Set<String> closure = new LinkedHashSet<>();
                    for (String m : members) {
                        for (String s : successors(m)) {
                            closure.add(s);
                            if (!memberSet.contains(s)) {
                                closure.addAll(reachable.get(s));
                            }
                        }
                    }
                    Set<String> shared = Collections.unmodifiableSet(closure);
                    for (String m : members) {
                        reachable.put(m, shared);
                    }
                }
            }
        }
    }
}
