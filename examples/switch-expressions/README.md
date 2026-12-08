# switch-expressions

**Rule S** (`docs/java12-guards.md`): a switch expression is treated as a lambda is (rule L): the declarations that determine its target type and its values keep their types. Java 14.

**Without it** (wildj before 2026-12-08):
- `toSink` (from signatures) and `toList` (with `--bodies`): `out` became `Sink<? super Source<Animal>>` or `List<? super Source<Animal>>`, and javac 21 rejected the call, a javac bug that ECJ doesn't have:
  ```
  SwitchExpressions.java: error: <captured wildcard> is not public in null; cannot be accessed from outside package
          out.put(switch (k) { case 0: yield a; default: { yield a; } });
  ```
- `receiver` (with `--bodies`): the switch expression used as a receiver isn't seen as a use of `a` and `b`, which became `Source<?>`, so `get()` returned a capture: "CAP#1 cannot be converted to Animal".

`plain` and `statement` (a switch statement, not an expression) are still generalized.

**Where:** `InfluenceEdges.switchExpression`; `fixContext` passes a `yield`'s context through to its switch expression. **Test:** `Java12GuardsTest.switchExpressions`.
