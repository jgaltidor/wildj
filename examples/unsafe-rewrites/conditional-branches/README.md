# A conditional expression's type

**Rule:** a declaration whose type determines a reference-typed branch of `c ? a : b` keeps its type. VarJ's unsafe rewrite 2; in wildj, `SafetyFacts.conditionalBranch`, collected in `InfluenceEdges`.

`Pred<T>` is contravariant, so `isNull()` and `equalTo()` would both return `Pred<? super T>`. In `equalTo`, `cond ? Preds.<T>isNull() : new EqPred<T>(target)`: each branch fits the new return type on its own, but under Java 6 and 7 rules the conditional's type is the branches' least upper bound, `Pred<? extends Object>`, which doesn't. The influence graph treats each branch as flowing to the return separately, so it doesn't see the conditional's type. (Under Java 8+ rules this example compiles: the conditional takes its target's type.)

With the rule, `isNull()` keeps `Pred<T>` and `equalTo()` still returns `Pred<? super T>`.

Copied from VarJ's `src/test/resources/knownissues/conditional/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 2.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
