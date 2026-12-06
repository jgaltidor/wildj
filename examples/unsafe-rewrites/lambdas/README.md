# Lambdas: their results and target types

**Rule L** (Phase 7c, [`docs/java8-guards.md`](../../../docs/java8-guards.md)): the declarations that determine a lambda's target type (by its context) or the type of its results keep their types, and so does anything whose value reaches them. The influence graph has no node for a lambda's parameters or result. In wildj, `InfluenceEdges.lambda` and `fixContext`.

```java
static Src<Box<String>> result(Box<String> x) {        // Src<R> { R get(); }
    Src<Box<String>> s = () -> x;
    return s;
}
// rewritten before the rule:
static Src<? extends Box<String>> result(Box<? extends String> x) {
    Src<? extends Box<String>> s = () -> x;            // error: bad return type in lambda expression
    return s;
}
```

`x` flows to the lambda's result, which the graph doesn't see. As `Box<? extends String>`, `x` no longer fits the result type `Box<String>`.

| Method in `Lambdas.java` | Without the rule | With it |
|---|---|---|
| `result` (expression body), `blockResult` (block body) | the parameter is generalized: **error** | the parameter keeps its type |
| `replace`: `l.replaceAll(e -> b)` (a class-library method's `UnaryOperator<E>`) | `b` is generalized: **error** | `b` keeps its type |
| `target`: a lambda assigned to a variable | the variable is generalized: compiles | the variable keeps its type (defensive) |
| `plain`: no lambda | generalized | still generalized |

**Source level:** Java 11. **Checked by** `Java8GuardsTest.lambdas`: each declaration's reason, and the original and rewritten copies compile with javac at `--release 11`.
