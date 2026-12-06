# A missed override when the erasures differ

**Rule:** an overriding method's parameters and the overridden method's are tied together (the same use-site variables, influence edges both ways), including overrides whose parameter types erase differently, where javac generates a bridge method. VarJ's unsafe rewrite 4 (from JScience's `Interpolator.Linear`); in wildj, `InfluenceEdges.overriding` and `hierarchy`, which use JDT's `overrides`.

```java
interface WithConcrete<P> { void m(P p, List<P> xs); }
class ConcreteImpl implements WithConcrete<String> {
    public void m(String p, List<String> xs) { xs.add(p); }
}
```

In method-body analysis the interface method has no body, so its `List<P>` became `List<?>`, and the implementation's `List<? super String>`: `ConcreteImpl is not abstract and does not override abstract method m(String,List<?>)`. VarJ had looked overrides up by erased signature, and `Object` vs `String` (or vs a bounded type variable's `Comparable`) don't match.

Copied from VarJ's `src/test/resources/knownissues/bridge/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 4.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
