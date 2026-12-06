# Ambiguous overload (Guava's `Futures.compose`)

**Rule:** the overload rule (see `overload-takes-over-call/`). VarJ's unsafe rewrite 3, as found in Guava; in wildj, `jdt/Overloads`.

`compose(Future<I>, ...)` calls `compose((LFut<I>) future, ...)`, where `LFut<V> extends Future<V>`. Without the rule, the second overload's parameter became `LFut<? extends I>` while the first's stayed `Future<I>` (an anonymous class captures it). Before, the second was more specific; after, neither is, and the call is ambiguous. With the rule, `compose(LFut<I>, ...)`'s parameter stays fixed (it's the more specific overload); its return type and the other declarations still change.

Copied from VarJ's `src/test/resources/knownissues/overload/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 3.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
