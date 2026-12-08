package io.github.jgaltidor.wildj.rewrite;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.influence.InfluenceGraph;
import io.github.jgaltidor.wildj.variance.VExpr.Var;

/**
 * Which declarations get their generalized types (VarJ's
 * {@code RewriteWildcardsBase.jadd} and {@code RewritesSelected.jadd}), from
 * the solved variances, the influence graph and the {@link SafetyFacts}. No
 * JDT here.
 *
 * <ul>
 * <li>The rewrite check ({@link #check}, VarJ's {@code rewriteCheck}): a node
 * passes if it's declared in the sources, its new type doesn't replace a
 * generic method's type parameter with {@code ?}, no fact keeps it fixed, and
 * the request doesn't exclude it.</li>
 * <li>A node is rewritable ({@link #isRewritable}) if it and every node it
 * reaches pass the check: generalizing it changes the types of what its value
 * flows to, which must be able to change too.</li>
 * <li>Without a selection, every rewritable declaration whose type can take
 * a more general wildcard gets its new type ({@code willRewrite}). With
 * {@code --only} names or a position, each selected rewritable declaration
 * does, with every declaration it reaches.</li>
 * <li>Variables declared together share their type's text, which changes only
 * if all of them get the same new type.</li>
 * </ul>
 */
public final class Rewrites {

    /** A declaration and its new type, with an explanation. */
    public record Rewrite(Declaration declaration, String newText, String explanation) {
    }

    private final InfluenceGraph.Evaluated graph;
    private final Function<? super Var, Variance> variances;
    private final SafetyFacts facts;
    private final DeclarationFilter filter;
    private final Map<String, Declaration> byNode = new HashMap<>();
    private final Map<String, Boolean> checked = new HashMap<>();
    private final Map<String, Boolean> rewritable = new HashMap<>();

    public Rewrites(List<Declaration> declarations, InfluenceGraph.Evaluated graph,
            Function<? super Var, Variance> variances, SafetyFacts facts, DeclarationFilter filter) {
        this.graph = graph;
        this.variances = variances;
        this.facts = facts;
        this.filter = filter;
        for (Declaration d : declarations) {
            byNode.put(d.node(), d);
        }
    }

    /** The influence graph for the solution. */
    public InfluenceGraph.Evaluated graph() {
        return graph;
    }

    /** VarJ's {@code rewriteCheck}. */
    public boolean check(String node) {
        return checked.computeIfAbsent(node, k -> failure(k) == null);
    }

    /** Why a node fails the rewrite check, or null if it passes. */
    public String failure(String key) {
        InfluenceGraph.Node node = graph.node(key);
        if (node == null || !node.fromSource()) {
            return "it's declared in the class library or the classpath";
        }
        Declaration d = byNode.get(key);
        if (d != null && d.type() instanceof TypeTemplate.Parameterized p
                && !p.args().stream().allMatch(a -> a.keepsMethodVariables(variances))) {
            return "its new type would replace a generic method's type parameter with ?";
        }
        String reason = facts.reason(key);
        if (reason != null) {
            return reason;
        }
        if (filter.excludes(qualifiedName(node.id()))) {
            return "it's excluded";
        }
        return null;
    }

    /** VarJ's {@code isRewritable}: the node and every node it reaches pass the check. */
    public boolean isRewritable(String node) {
        Boolean r = rewritable.get(node);
        if (r == null) {
            r = check(node) && graph.reachable(node).stream().allMatch(this::check);
            rewritable.put(node, r);
        }
        return r;
    }

    /**
     * Why a node isn't rewritable, or null if it is: its own check's failure,
     * or the first node it reaches that fails the check.
     */
    public String whyNotRewritable(String key) {
        String own = failure(key);
        if (own != null) {
            return own;
        }
        for (String r : graph.reachable(key)) {
            String f = failure(r);
            if (f != null) {
                InfluenceGraph.Node n = graph.node(r);
                String id = n == null ? r : n.id().startsWith("binary:") ? n.id().substring(7) : n.id();
                return "its value flows to " + id + ", which can't change: " + f;
            }
        }
        return null;
    }

    /** The rewrites, in the order of the declarations given. */
    public List<Rewrite> rewrites(List<Declaration> declarations) {
        Set<String> chosen = new LinkedHashSet<>();
        if (filter.selectsAll()) {
            for (Declaration d : declarations) {
                InfluenceGraph.Node n = graph.node(d.node());
                if (n != null && isRewritable(d.node()) && InfluenceGraph.mayPromoteWildcard(n, variances)) {
                    chosen.add(d.node());
                }
            }
        } else {
            for (Declaration d : declarations) {
                InfluenceGraph.Node n = graph.node(d.node());
                if (n != null && selects(d, n) && isRewritable(d.node())) {
                    chosen.add(d.node());
                    chosen.addAll(graph.reachable(d.node()));
                }
            }
        }
        // Variables declared together (List<T> a, b; for (T x = ..., y = ...)) share
        // their type's text, so it's one edit. Influence edges between them
        // (DECLARED_TOGETHER) make them rewritable together or not at all; the
        // check here is a safety net.
        Map<String, List<Declaration>> byText = new java.util.LinkedHashMap<>();
        for (Declaration d : declarations) {
            byText.computeIfAbsent(d.file() + "@" + d.offset() + "+" + d.length(), k -> new ArrayList<>()).add(d);
        }
        List<Rewrite> out = new ArrayList<>();
        for (List<Declaration> sharing : byText.values()) {
            Declaration d = sharing.get(0);
            String newText = d.type().newText(variances);
            boolean all = sharing.stream().allMatch(
                    x -> chosen.contains(x.node()) && x.type().newText(variances).equals(newText));
            if (all && !newText.equals(d.type().oldText())) {
                out.add(new Rewrite(d, newText, explain(d, newText)));
            }
        }
        return out;
    }

    /** Whether the selection (names or a position) selects a declaration. */
    private boolean selects(Declaration d, InfluenceGraph.Node n) {
        return filter.at() != null ? d.isAt(filter.at()) : filter.includes(qualifiedName(n.id()));
    }

    private String explain(Declaration d, String newText) {
        StringBuilder s = new StringBuilder();
        s.append(d.type().oldText()).append(" -> ").append(newText).append(':');
        List<String> why = new ArrayList<>();
        if (d.type() instanceof TypeTemplate.Parameterized p) {
            for (TypeTemplate.Argument a : p.args()) {
                Variance v = variances.apply(a.var());
                if (v.join(a.written()) != a.written()) {
                    why.add(" " + a.var().type() + "'s " + a.var().parameter() + " is " + v.description());
                } else if (a.inferred(variances) != a.written()) {
                    why.add(" the method's body lets type argument " + (p.args().indexOf(a) + 1) + " be "
                            + a.inferred(variances).description());
                }
            }
        }
        s.append(String.join(",", why)).append('.');
        int reached = (int) graph.reachable(d.node()).stream().filter(k -> !k.equals(d.node())).count();
        if (reached > 0) {
            s.append(" Its value flows to ").append(reached).append(reached == 1 ? " declaration" : " declarations")
                    .append(", which can take the new type.");
        }
        return s.toString();
    }

    /**
     * The qualified name a filter selects a node by, from VarJ's ID: the type
     * and the member's name ({@code pkg.Type#m(...)#param0} is
     * {@code pkg.Type.m}); a constructor, initializer or local in one is
     * selected through its member, a constructor through its type.
     */
    static String qualifiedName(String id) {
        int h = id.indexOf('#');
        if (h < 0) {
            return id;
        }
        String type = id.substring(0, h);
        if (type.endsWith(".")) {
            type = type.substring(0, type.length() - 1); // an anonymous class: Outer.#Anonymous
        }
        String rest = id.substring(h + 1);
        int end = rest.length();
        for (char c : new char[] {'(', '#'}) {
            int i = rest.indexOf(c);
            if (i >= 0 && i < end) {
                end = i;
            }
        }
        String member = rest.substring(0, end);
        return member.isEmpty() || member.startsWith("<") ? type : type + "." + member;
    }
}
