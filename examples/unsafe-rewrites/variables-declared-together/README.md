# Variables declared together share their type

**Rule:** variables declared in one declaration (`Iterator<Number> a = src, b = other;`, fields too) are rewritten together or not at all: they share one written type. VarJ's unsafe rewrite 8; in wildj, `DECLARED_TOGETHER` influence edges both ways (`InfluenceEdges.declaredTogether`).

```java
static Number f(Iterator<Number> src, Iterator<Number> other, List<Iterator<Number>> all) {
    Iterator<Number> a = src, b = other;
    all.add(a);        // a can't change
    return b.next();   // b could
}
```

Rewriting `b` rewrote the shared text, so `a` changed too and `all.add(a)` failed. Just skipping the shared text isn't sound either: `other`, whose value flows to `b`, would still be rewritten as if `b` changed.

Copied from VarJ's `src/test/resources/knownissues/shareddecl/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 8.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
