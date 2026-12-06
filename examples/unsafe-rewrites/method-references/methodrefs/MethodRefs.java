package methodrefs;

/** Rule M (docs/java8-guards.md): a method reference's target, method and qualifier. */
public class MethodRefs {

    // The method reference compares boxed's return type with Src<Box<String>>'s
    // get(): as Box<? extends String>, it would no longer match.
    static Box<String> boxed() {
        return new Box<String>("a");
    }

    static Src<Box<String>> supplier() {
        return MethodRefs::boxed;
    }

    // A referenced method's parameters keep their types too.
    static int size(Box<String> b) {
        return b.get().length();
    }

    static Fn<Box<String>, Integer> sizer() {
        return MethodRefs::size;
    }

    // The qualifier's type determines the method referred to.
    static Src<String> getter(Box<String> q) {
        return q::get;
    }
}
