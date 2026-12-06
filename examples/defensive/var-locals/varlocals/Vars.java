package varlocals;

import java.util.List;

/** Rule V (docs/java8-guards.md): a var local's type is inferred from its initializer. */
public class Vars {

    static Box<String> field = new Box<String>("a");

    // b's type is field's, whatever field's becomes; the analysis assumes each
    // declaration takes its own new type, so field keeps its type.
    static String read() {
        var b = field;
        return b.get();
    }

    // The same for an enhanced for over a var.
    static int loop(List<Box<String>> boxes) {
        int n = 0;
        for (var b : boxes) {
            n += b.get().length();
        }
        return n;
    }

    // A var local's own type isn't written, so there is nothing to rewrite.
    static String local(Box<String> p) {
        var q = p;
        return q.get();
    }
}
