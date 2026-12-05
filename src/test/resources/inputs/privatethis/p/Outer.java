package p;

/**
 * A private method of a nested class, called through another instance from the
 * enclosing class, so it constrains K: K is invariant. Looking for such uses
 * only inside Node would make K covariant and rewrite fill's parameter to
 * Node<? extends String>, which doesn't compile. wildj's cross-check found
 * that bug in VarJ before its v1.0.0 (VarJ's knownissues/nestedprivate/).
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
