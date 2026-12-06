# `? extends E[]` breaks indexing

**Rule:** in method-body analysis, a type argument that is an array type stays as written if the body indexes the value directly (`p.get(k)[i]`, `p.f[i]`). VarJ's unsafe rewrite 1; in wildj, `BodyUses` (`Call.indexed`) and `BodyBounds`.

```java
interface Table<K, V> { V get(K key); void put(K key, V value); }

static Integer first(Table<String, Integer[]> table) {   // the body only calls get
    return table.get("a")[0];
}
// rewritten without the rule:
static Integer first(Table<? super String, ? extends Integer[]> table) {
    return table.get("a")[0];   // error: array required, but CAP#1 found
}
```

`table.get("a")` now has a captured type, a type variable whose bound is `Integer[]`, and Java indexes only expressions of array type. Assigning it to an `Integer[]` local first, or reading `.length`, still compiles, so those uses keep the wildcard.

Copied from VarJ's `src/test/resources/knownissues/arraycapture/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 1.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
