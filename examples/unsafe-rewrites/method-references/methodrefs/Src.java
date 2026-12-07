package methodrefs;

/** A supplier: covariant in R. */
public interface Src<R> {
    R get();
}
