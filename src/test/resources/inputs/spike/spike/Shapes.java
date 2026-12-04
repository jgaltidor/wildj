package spike;

import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** Wildcards, arrays and nesting in member signatures (Java 7). */
class Source<T> {
    T next() { return null; }
    Iterator<? extends T> extendsIter() { return null; }
    void drainTo(List<? super T> sink) { }
    void sortWith(Comparator<? super T> cmp) { }
    List<?> unbounded() { return null; }
    T[] toArray() { return null; }
    void fill(List<T>[] lists) { }
    Map<String, List<? extends T>> nested() { return null; }
    static <S> Source<S> of(S s) { return null; }
}

/** Bounds on type parameters, generic methods, final and private fields. */
class Bounded<E extends Comparable<? super E>, F extends List<E>> {
    final E first = null;
    F rest;
    private E cached;
    private E shared;
    <U extends E> void addAll(Iterator<U> items) { }
    <V extends Comparator<? super E>> V comparator() { return null; }
    E max(Bounded<E, F> other) { return other.shared; }
    E cached() { return this.cached; }
}

/** Super types with wildcards, an inner class and a static nested class. */
abstract class Sub<A> extends Source<A> implements Iterable<List<? extends A>> {
    class Inner {
        A value;
        A get() { return value; }
    }
    static class Nested<B> {
        B b;
    }
}

interface Sink<C> {
    void accept(C c);
    Sink<? super C> self();
}
