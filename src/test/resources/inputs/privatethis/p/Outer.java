package p;

/**
 * A private method of a nested class, called through another instance from the
 * enclosing class. VarJ v1.0.0 looks for such uses only inside Node, infers K
 * covariant, and rewrites fill's parameter to Node<? extends String>, which
 * doesn't compile. wildj looks at the whole compilation unit: K is invariant.
 */
public class Outer {
    static class Node<K> {
        private K key;
        private void set(K k) { key = k; }
        K get() { return key; }
    }

    void fill(Node<String> n) {
        n.set("x");
    }
}
