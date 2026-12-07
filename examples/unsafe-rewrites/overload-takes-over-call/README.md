# Why only the least specific overload's parameters change

**Rule (the overload rule):** a parameter of an overloaded method or constructor may be generalized only if every competing overload beats the method (is more specific, judged on the original signatures). So in each overload set only the least specific method's parameters can change. VarJ's unsafe rewrite 3; in wildj, `jdt/Overloads`.

This is the motivating example: it shows why "the more specific overload may change as long as it stays more specific" isn't enough. Generalizing a method's parameters makes it accept more arguments, and the more specific overload then takes over calls that went to the other one:

```java
static String  m(Future<? extends Number> f) { return "general"; }   // less specific
static Integer m(LFut<Number> f)             { return 1; }           // more specific; LFut<V> extends Future<V>

static void call(LFut<Integer> f)          { String s = m(f); }   // an LFut<Integer> isn't an LFut<Number>: calls the first m
static void ignoresResult(LFut<Integer> f) { m(f); }
```

Generalize the second `m` to `m(LFut<? extends Number> f)`. It's still more specific than the first, but now it accepts an `LFut<Integer>`. With JDK 8's javac (`-source 1.6`, JDK 7's `rt.jar`):

| | `call` | `ignoresResult` |
|---|---|---|
| Before | compiles, calls `m(Future)` | compiles, calls `m(Future)` |
| After | **error:** `Integer cannot be converted to String` | compiles, but **calls `m(LFut)`** (in the bytecode: `invokestatic m:(LFut;)Integer`) |

The silent case is the worse one: a refactoring must not change which method runs. Generalizing only the least specific method can't do this: it can gain only calls that no other overload accepted.

What wildj does with this file: `m(LFut<Number>)` stays fixed in both modes ("the overload m(Future) isn't more specific..."); `call`'s and `ignoresResult`'s parameters become `LFut<? extends Integer>`; with `--bodies`, the least specific `m` becomes `m(Future<?> f)`. All of it compiles.

The rule's soundness argument and the alternatives it replaced are in VarJ's [`docs/known-unsafe-rewrites.md`](../../../varj/docs/known-unsafe-rewrites.md), issue 3 ("Why only the least specific overload"), which has this example as text; the same case is `steal` in VarJ's `knownissues/overloadrule/`. This file is new in wildj and will move into VarJ's `knownissues/`, where the rule comes from.

**Checked by** `CompileCheckTest` (`./gradlew build`, needs `JDK7_RT` and a JDK 8): wildj's rewrite, in both modes, adds no javac error (Java 7 source, JDK 7's `rt.jar`).
