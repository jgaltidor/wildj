package patterns;

/**
 * instanceof with a type pattern (Java 16) or a record pattern (Java 21).
 * Rule P keeps the operand's type: as Source<? extends Animal>, the tests
 * against Cell<Animal> and Pair<Animal, Animal> would be unchecked, which
 * javac rejects ("cannot be safely cast"), and the inferred record pattern
 * would type a and b from the generalized type (with --bodies).
 */
class Patterns {
    static Animal typePattern(Source<Animal> s) {
        if (s instanceof Cell<Animal> c) return c.value;
        return s.get();
    }

    static Animal negated(Source<Animal> s) {
        if (!(s instanceof Cell<Animal> c)) return s.get();
        return c.get();
    }

    static Animal recordPattern(Pair<Animal, Animal> p) {
        if (p instanceof Pair<Animal, Animal>(Animal a, Animal b)) return a;
        return null;
    }

    static Animal nestedRecordPattern(Pair<Source<Animal>, Animal> p) {
        if (p instanceof Pair<Source<Animal>, Animal>(Source<Animal> s, var b)) return s.get();
        return null;
    }

    static Animal inferredRecordPattern(Pair<Animal, Animal> p) {
        if (p instanceof Pair(var a, var b)) return a;
        return null;
    }

    // Java 16 also allows a plain instanceof against a type that isn't reifiable.
    static Animal plainInstanceof(Source<Animal> s) {
        if (s instanceof Cell<Animal>) return s.get();
        return null;
    }

    // A reifiable type: the operand is still kept (any pattern keeps it).
    static Animal reifiablePattern(Source<Animal> s) {
        if (s instanceof Cell<?> c) return s.get();
        return null;
    }

    // Away from patterns: still generalized.
    static Animal plain(Source<Animal> s) {
        return s.get();
    }

    // A pattern variable isn't a declaration wildj rewrites; what it flows to still is.
    static Animal bindingFlows(Object o) {
        if (o instanceof Cell<?> c && c.get() instanceof Animal a) return a;
        return null;
    }
}
