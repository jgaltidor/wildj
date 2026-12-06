# Varargs overloads

**Rule:** in the overload rule, a fixed-arity method always beats a varargs one and a varargs method never beats a fixed-arity one, since Java tries fixed-arity methods first (JLS 15.12.2). VarJ's unsafe rewrite 7; in wildj, `jdt/Overloads`.

```java
static String  m(Iterator<Number> a, Iterator<Number> b) { ... return "fixed"; }
static Integer m(Iterator<? extends Number>... cs)       { return cs.length; }
static void call(Iterator<Integer> ints) { Integer r = m(ints, ints); }   // calls the varargs m
```

VarJ's overload rule never saw a varargs method as varargs (an ExtendJ API that doesn't mean what its name says), so it generalized the fixed-arity `m` to `Iterator<? extends Number>` parameters, which then took the call over: `String cannot be converted to Integer`. With the rule, the fixed-arity `m` stays fixed, and the varargs `n`, which a fixed-arity `n` beats, gets its wildcard.

Copied from VarJ's `src/test/resources/knownissues/varargs/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 7.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
