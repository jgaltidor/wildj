package methodrefs;

/** Read-only, so covariant: a Box<String> can become a Box<? extends String>. */
public class Box<T> {
    private final T value;

    public Box(T value) {
        this.value = value;
    }

    public T get() {
        return value;
    }
}
