# patterns

**Rule P** (`docs/java12-guards.md`): the operand of an `instanceof` with a pattern or against a type that isn't reifiable, and the selector of a `switch` with pattern labels, keep their types. Java 16 and 21.

**Without it** (wildj before 2026-12-08), `typePattern`'s parameter became `Source<? extends Animal>`, and javac rejected the test:

```
Patterns.java: error: Source<CAP#1> cannot be safely cast to Cell<Animal>
        if (s instanceof Cell<Animal> c) return c.value;
```

The same for the record patterns (`Pair<CAP#1,CAP#2> cannot be safely cast to Pair<Animal,Animal>`) and each case of `SwitchPatterns` (`Shape<CAP#1> cannot be safely cast to Circle<Animal>`): 10 errors from signatures. With `--bodies`, `inferredRecordPattern`'s parameter became `Pair<?, ?>`, so its pattern's `a` was an `Object` ("Object cannot be converted to Animal"). ECJ reports the same errors.

**Where:** `InfluenceEdges.typeTest`, called from `newerJava`. **Test:** `Java12GuardsTest.patterns`; `plain` and `producerRead`, away from patterns, are still generalized.
