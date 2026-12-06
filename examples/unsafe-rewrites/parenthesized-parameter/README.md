# A parameter used in parentheses

**Rule:** in method-body analysis, `(p).m()`, `(p).f` and `for (x : (p))` are uses of `p` like `p.m()`. VarJ's unsafe rewrite 9; in wildj, `BodyUses` looks through parentheses.

```java
static void fill(List<Number> xs, Number n) {
    (xs).add(n);
}
```

VarJ didn't see the call through the parentheses, so nothing bounded `xs`'s type argument and it became `List<?>`: `(xs).add(n)` fails. With the rule, `xs` becomes `List<? super Number>`.

Copied from VarJ's `src/test/resources/knownissues/parens/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 9.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
