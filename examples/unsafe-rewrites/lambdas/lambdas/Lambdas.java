package lambdas;

import java.util.List;

/** Rule L (docs/java8-guards.md): a lambda's target type and its results. */
public class Lambdas {

    // x flows to the lambda's result, which the influence graph doesn't see:
    // as Box<? extends String>, the lambda would no longer return a Box<String>.
    static Src<Box<String>> result(Box<String> x) {
        Src<Box<String>> s = () -> x;
        return s;
    }

    // The same with a block body.
    static Src<Box<String>> blockResult(Box<String> y) {
        return () -> {
            return y;
        };
    }

    // A lambda given to a library method: replaceAll's UnaryOperator<E> takes
    // E from l's type, and the lambda returns b.
    static List<Box<String>> replace(Box<String> b, List<Box<String>> l) {
        l.replaceAll(e -> b);
        return l;
    }

    // A lambda's target: the variable it's assigned to keeps its type.
    static int target() {
        Fn<Box<String>, Integer> size = b -> b.get().length();
        return size.apply(new Box<String>("a"));
    }

    // Away from lambdas, rewrites go on as before.
    static String plain(Box<String> p) {
        return p.get();
    }
}
