# Overloads and overrides in every scope

**Rule:** the overload rule and the override links must see every overload and override a call or a subclass can see: in anonymous and local classes, through a type variable with an intersection bound (`<X extends Host & Other>`: `x.m(a)` sees both `Host.m` and `Other.m`), and among constructors. VarJ's unsafe rewrite 5; in wildj, `InfluenceEdges` collects every source type, including local and anonymous ones, and the type variables with several bounds, for `jdt/Overloads`.

Without it, an anonymous subclass's overload `m(Collection<Integer>)` made a call ambiguous once `A.m` was generalized, and its `put(List<Number>)` no longer overrode the generalized `A.put`. Overloaded constructors became ambiguous the same way.

Copied from VarJ's `src/test/resources/knownissues/scopes/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 5.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
