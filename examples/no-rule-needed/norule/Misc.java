package norule;

/**
 * Java 9–16 features that need no rule: local enums and interfaces, text
 * blocks, a diamond with an anonymous class, private interface methods. The
 * declarations near them are generalized and the result compiles.
 */
class Misc {
    static String text() {
        return """
            Hello, "world"
            """;
    }

    static Animal localTypes(Source<Animal> s) {
        enum Color { RED, GREEN }
        interface Reader { Animal read(Source<Animal> x); }
        Reader r = new Reader() {
            public Animal read(Source<Animal> x) { return x.get(); }
        };
        return Color.RED == Color.GREEN ? null : r.read(s);
    }

    static Animal anonymousDiamond(Source<Animal> s) {
        Source<Animal> wrapped = new Source<>() {
            public Animal get() { return s.get(); }
        };
        return wrapped.get();
    }

    static Animal take(Source<Animal> s) { return s.get(); }

    static Animal anonymousDiamondArg() {
        return take(new Source<>() {
            public Animal get() { return new Dog(); }
        });
    }

    interface Helper {
        default Animal both(Source<Animal> a) { return helper(a); }
        private Animal helper(Source<Animal> a) { return a.get(); }
    }
}
