package demo;

import java.util.function.Function;

/** A record (Java 16): JDT parses it; VarJ (Java 11) can't. */
public record Pair<A, B>(A first, B second) {
    public <C> Pair<C, B> mapFirst(Function<? super A, ? extends C> f) {
        return new Pair<>(f.apply(first), second);
    }
}
