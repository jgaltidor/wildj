package nested;
public class PolyGen {
    static <T> Box<T> wrap(T t) { return new Box<T>(t); }
    static Box<String> s = new Box<String>("a");
    static Box<Box<String>> f() { return wrap(s); }
    static void take(Box<Box<String>> b) { }
    static void g() { take(wrap(s)); }
}
