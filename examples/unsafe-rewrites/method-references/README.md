# Method references

**Rule M** (Phase 7c, [`docs/java8-guards.md`](../../../docs/java8-guards.md)): a method reference's target type (as for a lambda), the method or constructor it refers to (its return and parameters), and the declarations that determine its qualifier's type (`q::get`: `q`) keep their types. In wildj, `InfluenceEdges.methodReference`.

```java
static Box<String> boxed() { return new Box<String>("a"); }
static Src<Box<String>> supplier() { return MethodRefs::boxed; }
// rewritten before the rule:
static Box<? extends String> boxed() { ... }
static Src<? extends Box<String>> supplier() { return MethodRefs::boxed; }   // error: bad return type in method reference
```

| Method in `MethodRefs.java` | Without the rule | With it |
|---|---|---|
| `boxed`'s return, referred to by `supplier` | generalized: **error** | keeps its type |
| `size`'s parameter, referred to by `sizer` | generalized: compiles | keeps its type (defensive) |
| `getter`: `q::get`, the qualifier and the return | generalized: compiles | keep their types (defensive) |

**Source level:** Java 11. **Checked by** `Java8GuardsTest.methodReferences`.
