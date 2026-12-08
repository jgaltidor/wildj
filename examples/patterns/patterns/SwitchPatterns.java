package patterns;

/**
 * Pattern matching for switch over a sealed hierarchy (Java 21). Rule P keeps
 * the selector's type: as Shape<?> or Producer<? extends Animal>, each case's
 * test would be unchecked, which javac rejects.
 */
sealed interface Shape<T> permits Circle, Square { }
record Circle<T>(T t) implements Shape<T> { }
record Square<T>(T t) implements Shape<T> { }

sealed interface Producer<T> permits Fixed, Computed {
    T produce();
}
record Fixed<T>(T value) implements Producer<T> {
    public T produce() { return value; }
}
final class Computed<T> implements Producer<T> {
    private final Source<T> s;
    Computed(Source<T> s) { this.s = s; }
    public T produce() { return s.get(); }
}

class SwitchPatterns {
    static Animal typeCases(Shape<Animal> s) {
        return switch (s) {
            case Circle<Animal> c -> c.t();
            case Square<Animal> q -> q.t();
        };
    }

    static Animal recordCases(Shape<Animal> s) {
        return switch (s) {
            case Circle<Animal>(Animal a) -> a;
            case Square<Animal>(var a) -> a;
        };
    }

    static Animal statementSwitch(Producer<Animal> p) {
        switch (p) {
            case Fixed<Animal> f: return f.value();
            case Computed<Animal> c: return c.produce();
        }
    }

    // Away from patterns: still generalized.
    static Animal producerRead(Producer<Animal> p) {
        return p.produce();
    }
}
