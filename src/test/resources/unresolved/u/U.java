package u;

import java.util.Iterator;

class U {
    // Missing isn't on the classpath: JDT recovers its binding, with no type parameters.
    Object first(Missing<String> m) { return m.get(); }
    String next(Iterator<String> it) { return it.next(); }
}
