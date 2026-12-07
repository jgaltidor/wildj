# A value that becomes a nested type argument (open)

**Status: open.** wildj and VarJ v1.0.0 both make these rewrites, and javac rejects them under Java 7 and Java 8 rules. The write-up, with the errors and why it breaks, is [`docs/nested-type-arguments.md`](../../../docs/nested-type-arguments.md). The plan: fix it in VarJ first, as its next known unsafe rewrite, then port the rule and move this example's test out of `@Disabled`.

```java
static <T> Box<T> wrap(T t) { return new Box<T>(t); }
static Box<String> s = new Box<String>("a");
static Box<Box<String>> f() { return wrap(s); }
// rewritten:
static <T> Box<? extends T> wrap(T t) { ... }
static Box<? extends String> s = ...;
static Box<? extends Box<String>> f() { return wrap(s); }   // error: Box<CAP#1> cannot be converted to Box<? extends Box<String>>
```

`s` flows to `f`'s return, and the analysis checks only that `f`'s return can change. It changes at its top level, but the value lands inside a type argument (`T` in `Box<T>`), and the inner `Box<String>` stays as written. `Diamond.java` is the same with `new Box<>(inner)`.

**Source level:** Java 7 (the diamond). **Checked by** `CompileCheckTest.nestedTypeArgumentsCompileAfterRewriting`, `@Disabled` until the fix; without the annotation it fails with these errors.
