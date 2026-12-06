# A nested class's private members used from enclosing classes

**Rule:** a private member used only through `this` doesn't constrain its class's type parameters, and "only through `this`" is checked in the whole top-level class around it, where Java lets code use it (JLS 6.6.1). VarJ's unsafe rewrite 6; in wildj, `jdt/PrivateThisUses`.

```java
public class Outer {
    static class Node<K> {
        private K key;
        private void set(K k) { key = k; }
        K get() { return key; }
    }
    void fill(Node<String> n) { n.set("x"); }   // a private method, through another instance
}
```

VarJ had looked for such uses only in `Node` itself, so `set` didn't count, `K` came out covariant, and `fill(Node<String> n)` became `fill(Node<? extends String> n)`: `n.set("x")` fails. With the rule, `K` is invariant. The same bug two levels out is in the file too. (`src/test/resources/inputs/privatethis/` is wildj's own example of it, used by the variance and rewrite-log tests.)

Copied from VarJ's `src/test/resources/knownissues/nestedprivate/` (pinned `v1.0.0`), where VarJ's own regression test checks it; comments in the files that name docs mean VarJ's docs. The full write-up is VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 6.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
