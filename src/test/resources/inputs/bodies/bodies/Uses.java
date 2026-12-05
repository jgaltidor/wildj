package bodies;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Method bodies that use their parameters in each way the body analysis
 * (--bodies) looks at: wildj's Phase 5 test input, checked against VarJ.
 */

/** Reads its parameter only through a for loop: T becomes contravariant with --bodies. */
class Sink<T> {
    private final List<T> items = new ArrayList<T>();

    void addAll(List<T> xs) {
        for (T x : xs) {
            add(x);
        }
    }

    void add(T x) {
        items.add(x);
    }
}

/** Calls methods of its own generic type through a parameter. */
class Box<T> {
    T value;

    T get() {
        return value;
    }

    void set(T t) {
        value = t;
    }

    /** Only reads other: Box<? extends T> would do. */
    void copyFrom(Box<T> other) {
        set(other.get());
    }

    /** Only writes other: Box<? super T> would do. */
    void copyTo(Box<T> other) {
        other.set(value);
    }

    /** Reads a field through the parameter. */
    void readField(Box<T> other) {
        value = other.value;
    }

    /** Writes a field through the parameter. */
    void writeField(Box<T> other) {
        other.value = value;
    }

    /** Passes the parameter on to a parameter of the same generic type. */
    void forward(Box<T> other) {
        copyFrom(other);
    }

    /** Assigns the parameter to a local of another generic type: no help from the body. */
    Object keep(Box<T> other) {
        Object o = other;
        return o;
    }
}

/** A method that iterates over a map's keys: an inherited method, so no help. */
class Keys<K> {
    int count(Map<K, String> m) {
        int n = 0;
        for (K k : m.keySet()) {
            n++;
        }
        return n;
    }
}

/** Overriding: the parameters of related methods share their use-site variables. */
abstract class Base<T> {
    abstract void take(List<T> xs);
}

class Reader<T> extends Base<T> {
    @Override
    void take(List<T> xs) {
        Iterator<T> it = xs.iterator();
        it.next();
    }
}

/** Indexes an array type argument directly: it stays invariant. */
class Rows<T> {
    T first(List<T[]> rows) {
        return rows.get(0)[0];
    }
}
