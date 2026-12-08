# Whole runs through VarJ's harness: the differences

`scripts/experiments.py run` runs the `wildj` command on the paper's five libraries, in both modes, and writes VarJ's run layout; `scripts/experiments.py compare` is VarJ's comparison of that run with VarJ's reference run (`varj/experiments/baseline-extendj/`). This file explains every difference that comparison shows. Last checked 2026-12-06 (wildj at the `type-variable-params` branch, VarJ `v1.0.0` retagged with its unsafe rewrite 10; first checked in Phase 6b).

## Summary

- **Type parameter variances:** identical in every library and mode (1,216).
- **Rewrite then compile:** passes in every library and mode: the rewritten sources have no javac errors the originals don't (JDK 8's javac, Java 6 source, JDK 7's `rt.jar`; Apache's originals have 3 errors, kept).
- **Rewrite logs:** identical, except 2 more edits in Guava in each mode, both compiling.
- **Trove:** identical in everything but the running time.
- **Everything else** comes from two causes, described below. Neither is a rule difference.

## Cause 1: calls ExtendJ can't resolve

ExtendJ can't resolve 63 calls in these libraries (20 in JScience, 1 in Apache, 41 in Guava, 1 in JPaul; listed as `unresolved` in `src/test/resources/oracle/varj-flows/`). Most are generic calls whose inference ExtendJ gets wrong. VarJ adds no flows for them and treats the declarations they involve as unsafe to rewrite. JDT resolves all of them, so the `wildj` command adds their flows and decides those declarations with the usual rules.

The oracle tests (`StatsOracleTest`, `RewriteOracleTest`, `InfluenceOracleTest`) run the analysis with these calls marked unresolved and match VarJ exactly, except the differences in `src/test/resources/oracle/*-differences.tsv`. The `wildj` command differs from those tests only in resolving these calls. So every difference below comes from one of them, and the compile check covers the edits they allow.

| Library | Declarations that change (both modes unless noted) | The calls |
|---|---|---|
| JScience | `MeasureFormat.NumberUnit#parseCompound`'s local `unit@143` and `AmountFormat.PlusMinusError#parse`'s local `unit@178`: fixed → rewritable (their type doesn't change). With `--bodies`, `SparseVector#valueOf`'s `param0` too. `Polynomial#compose(Polynomial)`'s return: rewritable → fixed. | `valueOf` at `MeasureFormat.java:147–159`, `AmountFormat.java:180`, `SparseVector.java:146`; the second `compose` at `Polynomial.java:278`, the one ExtendJ doesn't resolve (in the oracle tests it makes `Function#compose`'s and `Polynomial#compose(Function)`'s returns rewritable instead: `oracle/rewrite-differences.tsv`) |
| Apache | `TransformedBag#uniqueSet`'s local `set@104` and `TransformedCollection#transformer`: fixed → rewritable (their type doesn't change) | `TransformedSet.decorate(set, transformer)` at `TransformedBag.java:105` |
| Guava | 17 declarations: 14 fixed → rewritable, 3 `copyOf` returns (`ImmutableList`, `ImmutableSet`, `ImmutableSortedSet`) rewritable → fixed. Two get a new type: `Ordering#immutableSortedCopy`'s `param0` (`Iterable<? extends E>`) and `ImmutableSortedSet#copyOf(Collection)`'s local `naturalOrder@298` (`Ordering<? super E>`): the 2 extra edits | the `copyOf`, `concat`, `asList` and `iterator` calls in `ImmutableList`, `ImmutableSet`, `ImmutableSortedSet`, `ImmutableSortedMap`, `Ordering`, `Sets` and others (`Ordering.java:532`, `ImmutableSortedSet.java:299`, for the edits). Since unsafe rewrite 14's rule (2026-12-07), wildj also keeps the returns of `Ordering#sortedCopy` and its two overrides, which VarJ keeps because the call it can't resolve has them as an argument (`ImmutableList.copyOf(sortedCopy(iterable))` at `Ordering.java:532`): wildj resolves `copyOf`, a generic method, so the rule keeps them; before it, these 3 were among the declarations fixed in VarJ and rewritable in wildj |
| JPaul | `DiGraph#subDiGraph`'s `param0`: fixed → rewritable (its type doesn't change) | `DiGraph.diGraph(...)` at `DiGraph.java:698` |

The totals change accordingly (classes only, both modes):
- `totalRewritablePDecls`: JScience +1 (sig) and +2 (bodies), Apache +2, Guava +11, JPaul +1; `totalRewritableVDecls`: JScience +2, Apache +1, Guava +5.
- `totalRewritten` and `totalRewrittenVDecls`: Guava +2 (the 2 edits).
- `totalFlowsTo` (so `averageFlowsToSize`): JScience +916 (sig) and +915 (bodies), Guava +1,566 and +1,731 (interfaces +9 and +12): the resolved calls' flows. JPaul with `--bodies` −1. Apache with `--bodies` −12 (`averageFlowsToSize` −0.01): two `addComposited(Collection, Collection)` methods store their parameters into an array passed to the varargs `addComposited(Collection...)`, and VarJ bounds them with a use-site variable ExtendJ creates for the varargs parameter, which wildj doesn't have (`oracle/stats-differences.tsv`; not from an unresolved call). `totalRewritableFlowsTo`: Guava +15.

## Cause 2: line numbers in Guava's CharMatcher

`CharMatcher.And#and`'s and `CharMatcher.Or#or`'s local `newComponents` are at lines 608 and 638 in wildj, 614 and 644 in VarJ. ExtendJ counts the escaped Unicode line separators in `CharMatcher.java`'s strings as line breaks; JDT, like the JLS, doesn't. The comparison shows each as one declaration only in the baseline and one only in the current run. This is the difference already in `oracle/candidates-differences.tsv`.

## Running it

```
export JDK7_RT=... JDK8_HOME=...      # the libraryTest variables
scripts/experiments.py run            # all libraries, both modes, about 2 minutes
scripts/experiments.py compare        # Markdown: totals, per-item and rewrite differences, compile check
```

`run --lib JPaul --mode sig rewrite` runs part of it; `--keep-sources` keeps the rewritten copies. If a change makes the comparison differ from what this file explains, explain the new difference here (or fix it).
