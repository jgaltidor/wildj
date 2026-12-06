# Overloads that can't take the same arguments don't compete

**Refinement of the overload rule:** two overloads don't compete if, at some position before any varargs parameter, one parameter is primitive and the other a reference type that the primitive's box class isn't a subtype of: no argument can be both. So `THashMap(int)` doesn't keep `THashMap(TObjectHashingStrategy<K>)` fixed (as in Trove, where the cruder rule lost 20 rewrites per mode). `int` still competes with `Object`, `Number`, `Comparable` or `Integer`, because of boxing. It stays sound after a rewrite because a wildcard doesn't change a type's erasure. In wildj, `Overloads.mayTakeSameArguments`.

Copied from VarJ's `src/test/resources/knownissues/primitive/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 3 ("Overloads that never take the same arguments").

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
