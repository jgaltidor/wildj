package patterns;

class Animal { }
class Dog extends Animal { }

/** Covariant: only produces T. */
interface Source<T> { T get(); }

/** Contravariant: only consumes T. */
interface Sink<T> { void put(T t); }

/** Covariant, a class with a final field. */
final class Cell<T> implements Source<T> {
    final T value;
    Cell(T value) { this.value = value; }
    public T get() { return value; }
}

record Pair<A, B>(A first, B second) { }
