# records

**Rule R** (`docs/java12-guards.md`): a record's canonical constructor's parameters (implicit, compact or written), its accessors' returns and its components keep their types. Java 16.

**Without it** (wildj before 2026-12-08), javac reported 9 errors in the rewrites from signatures:

```
Records.java: error: invalid accessor method in record ExplicitAccessor
Records.java: error: invalid canonical constructor in record CanonicalCtor
Records.java: error: incompatible types: Source<CAP#1> cannot be converted to Source<Animal>
```

The last kind came from values passed to an implicit canonical constructor (`new Holder(s)`, `this(a)`, `new WithSink(s)`, `new Generic<>(a, b)`) or assigned to a compact constructor's implicit parameter (`src = wrap(src)`): those members have no declaration to rewrite, but the influence graph treated them as changeable. ECJ reports the same errors.

A record's other members (`WithMethods`, the local record's `read`), `NonCanonicalCtor`'s `b` and a record type's own variance (`firstOf`'s `Pair<? extends Animal, ? extends Animal>`) are still generalized.

**Where:** `InfluenceEdges.record` and `compactParameters`. **Test:** `Java12GuardsTest.records`.
