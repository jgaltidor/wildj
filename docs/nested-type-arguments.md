# Unsafe rewrite: a value that becomes a nested type argument

Found 2026-12-06 while working on Phase 7c (`docs/java8-guards.md`). **Fixed** 2026-12-06: first in VarJ, as its unsafe rewrite 10 (VarJ PR #35, retagged into `v1.0.0`; its `docs/known-unsafe-rewrites.md`), then here, by the same rule ([the fix](#the-fix)).

It's a Java 7 bug, not a Java 8 one: the rewritten code failed under both Java 7's and Java 8's javac. It didn't show up in the paper's five libraries, whose rewritten sources compiled with no new errors (`CompileCheckTest`).

## The example

`Box` is read-only, so the analysis infers that `T` is covariant and gives `Box<String>` declarations the type `Box<? extends String>`:

```java
public class Box<T> {
    private final T value;
    public Box(T value) { this.value = value; }
    public T get() { return value; }
    public static <T> Box<T> of(T value) { return new Box<T>(value); }
}
```

Two uses, before and after `wildj rewrite --source 7` before the fix (VarJ made the same edits):

Through a generic method:
```diff
 public class PolyGen {
-    static <T> Box<T> wrap(T t) { return new Box<T>(t); }
-    static Box<String> s = new Box<String>("a");
-    static Box<Box<String>> f() { return wrap(s); }
-    static void take(Box<Box<String>> b) { }
+    static <T> Box<? extends T> wrap(T t) { return new Box<T>(t); }
+    static Box<? extends String> s = new Box<String>("a");
+    static Box<? extends Box<String>> f() { return wrap(s); }        // error
+    static void take(Box<? extends Box<String>> b) { }
     static void g() { take(wrap(s)); }                                // error
 }
```

Through a diamond:
```diff
 public class Diamond {
-    static Box<String> inner = new Box<String>("a");
-    static Box<Box<String>> outer() {
-        Box<Box<String>> r = new Box<>(inner);
+    static Box<? extends String> inner = new Box<String>("a");
+    static Box<? extends Box<String>> outer() {
+        Box<? extends Box<String>> r = new Box<>(inner);              // error
         return r;
     }
-    static void take(Box<Box<String>> b) { }
+    static void take(Box<? extends Box<String>> b) { }
     static void arg() { take(new Box<>(inner)); }                     // error
 }
```

javac's errors, with JDK 8's javac against JDK 7's `rt.jar` (the originals compile with none at either level):

| Sources | `-source 1.7` | `-source 1.8` |
|---|---|---|
| Original | 0 errors | 0 errors |
| Rewritten | 4 errors | 4 errors |

At `-source 1.7`, for `f`:
```
error: incompatible types: Box<CAP#1> cannot be converted to Box<? extends Box<String>>
    static Box<? extends Box<String>> f() { return wrap(s); }
  where CAP#1,CAP#2 are fresh type-variables:
    CAP#1 extends Box<CAP#2> from capture of ? extends Box<CAP#2>
    CAP#2 extends String from capture of ? extends String
```
At `-source 1.8`:
```
error: incompatible types: inference variable T has incompatible bounds
    static Box<? extends Box<String>> f() { return wrap(s); }
    upper bounds: Box<String>,Object
    lower bounds: Box<CAP#1>
  where CAP#1 is a fresh type-variable:
    CAP#1 extends String from capture of ? extends String
```

## Why it breaks

Before the rewrite, `wrap(s)` infers `T = Box<String>` and returns `Box<Box<String>>`, which matches `f`'s return type. After it, `s` is `Box<? extends String>`, so `T` becomes `Box<CAP#1>`, where `CAP#1` is some unknown subtype of `String`. `f`'s new return type is `Box<? extends Box<String>>`, so the value needs `Box<CAP#1>` to be a subtype of `Box<String>`, and it isn't: `Box<String>` has no wildcard, so its type argument must be exactly `String`.

The analysis sees that `s` flows to `f`'s return (`wrap`'s return type depends on its parameter, VarJ's `returnTypeDependsOnParam`) and checks that `f`'s return can change. It can, but only at its top level: the rewrite generalizes `f`'s outer type argument and leaves the inner `Box<String>` as it was. To accept the new value, `f`'s return would need `Box<? extends Box<? extends String>>`. The influence graph's edges say "this declaration's type must change too", not "must change in the position the value lands in". A value that lands inside a type argument of the destination (here, as `T` in `Box<T>`) needs the destination's nested type argument to change, which no rewrite does. The diamond is the same, with `new Box<>(inner)` inferring the class's `T` from `inner`.

The breaking cases found, all in VarJ's example, have one thing in common: the value is passed to a parameter whose type is a type variable (`T t`). Its whole type, with the new wildcard, becomes that variable's type argument, inferred or given at the call, so the wildcard lands inside every type the variable appears in:

| Call | Example |
|---|---|
| A generic method whose result nests `T` | `return wrap(s)` with `<T> Box<T> wrap(T t)` |
| A diamond | `new Box<>(inner)` |
| A constructor with explicit type arguments (Java 5) | `new Box<Box<String>>(a)` |
| A method with explicit type arguments | `TypeVarParams.<Box<String>>wrap(b)` |
| `T` fixed by another parameter, no result needed | `both(c, l)` with `<T> void both(T x, List<T> xs)` and `l` a `List<Box<String>>` |

A parameter with `T` inside a type argument (`Src<T> src`, `Src<? extends T> src`, with results `Box<T>` or `Sink<T>`) doesn't break, under Java 7 or 8: the parameter's own rewrite (`Src<? extends T>`) takes the argument's wildcard, or, if the parameter can't change, the influence edge keeps the argument.

## The fix

**A method's or constructor's parameter whose type is a type variable keeps its type.** A declaration whose value is passed to one reaches a node that fails the rewrite check, so it isn't rewritten either. VarJ already did this for instance methods (because of overriding); the fix extends it to static methods and constructors. In wildj it's `InfluenceEdges.signatureFacts`; in VarJ, `ParameterDeclaration.rewriteCheck`.

**What it costs**, edits per mode on the paper's libraries at Java 7 (VarJ's and wildj's results agree):

| | JScience | Apache | Guava | Trove | JPaul |
|---|---|---|---|---|---|
| Before | 236 / 238 | 292 / 320 | 258 / 288 | 93 / 105 | 112 / 157 |
| The fix | same | −4 | −3 | same | −1 |

All 8 lost rewrites are locals whose `getKey()` or `getValue()` result is passed to such a parameter (`DSUtil.checkEq(E, E)`, `EqualPredicate.getInstance(T)`, `new DefaultMapEntry<K, V>(e.getKey(), e.getValue())`). They were safe, since a capture of `K` still fits `K`. The rule gives them up because it doesn't look at the argument's type, to stay simple.

**Alternatives measured with a prototype, not adopted:**
- *The same rule, exempting a type variable used only as whole parameter and return types, with no generic bound and no explicit type arguments* (`<T> T pick(T a, T b)`, which is safe): saves 1 rewrite (JPaul) for three more conditions.
- *Keep every argument of a call to a generic method or diamond whose parameter mentions the call's type parameters*: costs Apache −20 / −15, Guava −32 / −47 and JPaul −2 / −4, losing many safe rewrites like Apache's `transformedBag`.

## Why not generalize the nested types instead

Another fix would rewrite the destination's nested type arguments too: for a covariant outer type, `Box<Box<String>>` becomes `Box<? extends Box<? extends String>>`, which accepts `Box<Box<CAP#1>>`. The outer type must be covariant at that position: `List<Box<? extends T>>` isn't a supertype of `List<Box<T>>`, and under a contravariant one, generalizing the inner type makes the whole type more specific.

It fixes `f` and `take` above, but by itself it breaks other code, because it changes what reading the value gives:

```java
static void elements(Box<Box<String>> bb) {
    List<Box<String>> l = new ArrayList<Box<String>>();
    l.add(bb.get());
}
// with the nested rewrite: elements(Box<? extends Box<? extends String>> bb)
//   error: no suitable method found for add(CAP#1)        (Java 7 and 8)
```

With the top-level rewrite (`Box<? extends Box<String>>`), `bb.get()` still returns a subtype of `Box<String>`. VarJ's rules, and wildj's, rely on this: a top-level wildcard by declaration-site variance keeps every member's result a subtype of its old type, so uses through members need no influence edges. A nested wildcard drops that guarantee. Making it sound would need influence edges from nested type-argument positions to wherever member results flow (here `bb.get()` into `l.add`), only definition-site covariance at nested levels (`--bodies`' use-site variances don't look at uses of elements), and examples like `elements` as tests. It also doesn't cover every breaking case: `both(c, l)` has no destination to generalize, and explicit type arguments are written in expressions, which aren't rewritten. It would be a precision extension beyond VarJ, not a fix, to design in VarJ first. **Decided against (2026-12-06)**, because of the `elements` example: it isn't pursued.

## Where the files are

VarJ's `src/test/resources/knownissues/typevarparams/TypeVarParams.java`: every breaking case above, and the `Src<T>` shapes that stay safe. VarJ's `UnsafeRewriteRegressionTest` checks it, and wildj's `CompileCheckTest` rewrites and compiles it, signature-only and with `--bodies`, as Java 7 (examples/README.md). The `elements` counterexample is here only: it argues against a rule neither tool has.
