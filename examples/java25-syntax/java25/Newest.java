package java25;

import java.util.List;

interface Source<T> { T get(); }
record Pair<A, B>(A first, B second) { }

/** Java 22: unnamed variables and patterns; Java 25: flexible constructor bodies. */
class Newest {
    static int count(List<Source<Object>> xs) {
        int n = 0;
        for (Source<Object> _ : xs) n++;
        return n;
    }

    static Object first(Object o) {
        if (o instanceof Pair<?, ?>(var a, _)) return a;
        return switch (o) {
            case Pair<?, ?>(_, var b) -> b;
            default -> null;
        };
    }

    static Object read(Source<Object> s) {
        try { return s.get(); } catch (RuntimeException _) { return null; }
    }
}

class Base {
    Base(Source<Object> s) { s.get(); }
}

class Derived extends Base {
    Derived(Source<Object> s) {
        if (s == null) throw new IllegalArgumentException();
        super(s);
    }
}
