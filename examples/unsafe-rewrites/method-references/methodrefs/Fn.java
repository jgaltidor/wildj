package methodrefs;

/** A function: contravariant in A, covariant in B. */
public interface Fn<A, B> {
    B apply(A a);
}
