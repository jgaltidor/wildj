package switchexpressions;

class Animal { }
class Dog extends Animal { }

/** Covariant: only produces T. */
interface Source<T> { T get(); }

/** Contravariant: only consumes T. */
interface Sink<T> { void put(T t); }
