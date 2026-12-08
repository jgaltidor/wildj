package switchexpressions;

import java.util.List;
import java.util.function.Supplier;

/**
 * Switch expressions (Java 14). Rule S treats a switch expression as rule L
 * treats a lambda: the declarations that determine its target type and its
 * values keep their types. Two rewrites broke without it:
 * - receiver, with --bodies: the switch expression used as a receiver isn't
 *   seen as a use of a and b, which became Source<?>, so get() returned the
 *   capture, not an Animal;
 * - toSink, toList: once out became List<? super Source<Animal>> (or a Sink<?
 *   super ...>), javac 21 rejects a switch expression whose target type is a
 *   captured wildcard ("<captured wildcard> is not public in null"; ECJ
 *   accepts it, and so does javac for a conditional expression).
 */
class SwitchExpressions {
    static Animal receiver(int k, Source<Animal> a, Source<Animal> b) {
        return (switch (k) { case 0 -> a; default -> b; }).get();
    }

    static void toList(int k, Source<Animal> a, Source<Animal> b, List<Source<Animal>> out) {
        out.add(switch (k) { case 0 -> a; default -> b; });
    }

    static void toSink(int k, Source<Animal> a, Sink<Source<Animal>> out) {
        out.put(switch (k) { case 0: yield a; default: { yield a; } });
    }

    static Source<Animal> toReturn(int k, Source<Animal> a, Source<Animal> b) {
        return switch (k) { case 0 -> a; default -> b; };
    }

    static Animal lambdaInArm(int k, Source<Animal> a) {
        Supplier<Animal> f = switch (k) { case 0 -> () -> a.get(); default -> () -> null; };
        return f.get();
    }

    // Away from switch expressions: still generalized.
    static Animal plain(Source<Animal> s) { return s.get(); }

    // A switch statement isn't an expression: no rule.
    static Animal statement(int k, Source<Animal> a) {
        switch (k) {
            case 0 -> { return a.get(); }
            default -> { return null; }
        }
    }
}
