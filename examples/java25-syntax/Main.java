// Java 25: compact source file with an instance main
void main() {
    System.out.println(greet(() -> "hi"));
}

String greet(java.util.function.Supplier<String> s) { return s.get(); }
