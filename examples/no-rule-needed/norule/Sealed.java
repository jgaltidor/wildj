package norule;

/** Sealed classes and interfaces (Java 17): overriding methods change together, as in any hierarchy. */
sealed interface Feeder permits DogFeeder, CatFeeder, RecordFeeder {
    Animal feed(Source<Animal> s);
}

final class DogFeeder implements Feeder {
    public Animal feed(Source<Animal> s) { return s.get(); }
}

non-sealed class CatFeeder implements Feeder {
    public Animal feed(Source<Animal> s) { return s.get(); }
}

class Kitten extends CatFeeder {
    @Override public Animal feed(Source<Animal> s) { return s.get(); }
}

record RecordFeeder(int n) implements Feeder {
    public Animal feed(Source<Animal> s) { return s.get(); }
}

abstract sealed class Base permits Leaf {
    abstract void accept(Sink<Dog> sink, Dog d);
}

final class Leaf extends Base {
    void accept(Sink<Dog> sink, Dog d) { sink.put(d); }
}
