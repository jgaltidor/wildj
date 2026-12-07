package nested;
public class Diamond {
    static Box<String> inner = new Box<String>("a");
    static Box<Box<String>> outer() {
        Box<Box<String>> r = new Box<>(inner);
        return r;
    }
    static void take(Box<Box<String>> b) { }
    static void arg() { take(new Box<>(inner)); }
}
