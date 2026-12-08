package records;

import java.util.List;

/**
 * Records (Java 16). Rule R keeps a record's canonical constructor's
 * parameters, its accessors' returns and its components: javac requires them
 * to have exactly the components' types, and the implicit ones have no
 * declaration to rewrite, so values passed to them keep their types.
 */
record Holder(Source<Animal> src) { }

record ExplicitAccessor(Source<Animal> src) {
    // "invalid accessor method" if its return is generalized
    public Source<Animal> src() { return src; }
}

record CanonicalCtor(Source<Animal> src) {
    // "invalid canonical constructor" if its parameter is generalized
    CanonicalCtor(Source<Animal> src) { this.src = src; }
}

record CompactCtor(Source<Animal> src) {
    // the compact constructor's parameter is implicit: wrap's return flows to it
    CompactCtor { src = wrap(src); }
    static Source<Animal> wrap(Source<Animal> s) { return s; }
}

record NonCanonicalCtor(Source<Animal> src) {
    // a's flow to the implicit canonical constructor keeps it; b is still generalized
    NonCanonicalCtor(Source<Animal> a, Source<Animal> b) { this(a); b.get(); }
}

record WithSink(Sink<Dog> sink) {
    static WithSink of(Sink<Dog> s) { return new WithSink(s); }
}

record Generic<T>(Source<T> src, Sink<T> sink) {
    static <T> Generic<T> of(Source<T> a, Sink<T> b) { return new Generic<>(a, b); }
}

record WithMethods(Source<Animal> src) {
    // a record's other members are ordinary methods: still generalized
    Animal first(Source<Animal> other) { return other.get(); }
    static Animal of(Source<Animal> s) { return s.get(); }
}

record Pair<A, B>(A first, B second) { }

class RecordClient {
    static Holder build(Source<Animal> s) { return new Holder(s); }
    static void accessorToFixed(Holder h, List<Source<Animal>> out) { out.add(h.src()); }
    // a record type's own variance: Pair is covariant in A and B
    static Animal firstOf(Pair<Animal, Animal> p) { return p.first(); }

    static Animal localRecord(Source<Animal> s) {
        record Local(Source<Animal> inner) {
            Animal read(Source<Animal> x) { return x.get(); }
        }
        return new Local(s).inner().get();
    }
}
