# Unsafe rewrite: a value that becomes a nested type argument

Found 2026-12-06 while working on Phase 7c (`docs/java8-guards.md`). **Open**: not fixed yet. VarJ v1.0.0 makes the same rewrites, so the plan is to fix it in VarJ first, as its next known unsafe rewrite (its `docs/known-unsafe-rewrites.md`, in VarJ's own terms), then port the rule to wildj and move the `varj/` pin.

It's a Java 7 bug, not a Java 8 one: the rewritten code fails under both Java 7's and Java 8's javac. It doesn't show up in the paper's five libraries, whose rewritten sources compile with no new errors (`CompileCheckTest`).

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

Two uses, before and after `wildj rewrite --source 7` (VarJ makes the same edits):

**PolyGen.java**, through a generic method:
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

**Diamond.java**, through a diamond:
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

## Where the files are

`examples/unsafe-rewrites/nested-type-arguments/` (`Box.java`, `PolyGen.java`, `Diamond.java`). `CompileCheckTest.nestedTypeArgumentsCompileAfterRewriting` rewrites and compiles them; it's `@Disabled` until the fix, and without the annotation it fails with the errors above. The fix will add the example to VarJ's `src/test/resources/knownissues/` too.
