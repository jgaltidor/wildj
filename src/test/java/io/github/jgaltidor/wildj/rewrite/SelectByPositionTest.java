package io.github.jgaltidor.wildj.rewrite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.api.SelectedDeclaration;
import io.github.jgaltidor.wildj.api.SourcePosition;
import io.github.jgaltidor.wildj.jdt.JdtAnalyzer;

/**
 * {@link AnalysisOptions#at()}: a position selects one declaration (by its
 * name or anywhere in its type) and the declarations its value flows to, and
 * nothing else; the result names it, and says why if it can't be generalized.
 */
class SelectByPositionTest {

    private static final String SOURCE = """
            package sel;

            import java.util.Collections;
            import java.util.Iterator;

            interface Source<T> { T next(); }
            interface Sink<T> { void put(T value); }
            class Cat {}

            class Shelter {
                static void adopt(Sink<Cat> home, Cat cat) { home.put(cat); }
                static void move(Source<Cat> from, Sink<Cat> to) { relay(from.next(), to); }
                static void move(Source<Cat> from, Sink<Cat> to, int times) { to.put(from.next()); }
                static void relay(Cat cat, Sink<Cat> next) { next.put(cat); }
                static Source<Cat> source(final Cat cat) { return new Source<Cat>() { public Cat next() { return cat; } }; }
                static Cat local(Source<Cat> given) { Source<Cat> mine = given, yours = given; return mine.next(); }
            }

            class Cats implements Iterable<Cat> {
                public Iterator<Cat> iterator() { return Collections.<Cat>emptyList().iterator(); }
            }
            """;

    @TempDir
    Path tmp;

    private Path file;

    /** The rewrite with the position at the start of {@code text}, plus {@code shift}, in the source. */
    private Analyzer.RewriteResult at(String text, int shift, boolean bodies, List<String> exclude)
            throws IOException {
        if (file == null) {
            file = Files.createDirectories(tmp.resolve("sel")).resolve("Shelter.java");
            Files.writeString(file, SOURCE);
        }
        int offset = SOURCE.indexOf(text);
        assertTrue(offset >= 0 && SOURCE.indexOf(text, offset + 1) < 0, "not unique: " + text);
        AnalysisOptions options = AnalysisOptions.DEFAULT.withBodies(bodies)
                .withPosition(new SourcePosition(file, offset + shift), exclude);
        Analyzer.RewriteResult result = new JdtAnalyzer().rewrite(
                new AnalysisRequest(List.of(file), List.of(), null, "8", options));
        assertEquals(List.of(), result.problems());
        return result;
    }

    private Analyzer.RewriteResult at(String text, boolean bodies) throws IOException {
        return at(text, 0, bodies, List.of());
    }

    /** Each edit as {@code line: old -> new}. */
    private static List<String> edits(Analyzer.RewriteResult result) {
        List<String> lines = new ArrayList<>();
        for (Edit e : result.edits()) {
            int line = (int) SOURCE.substring(0, e.offset()).chars().filter(c -> c == '\n').count() + 1;
            lines.add(line + ": " + e.oldType() + " -> " + e.replacement());
        }
        return lines;
    }

    private static List<String> selected(Analyzer.RewriteResult result) {
        return result.selected().stream().map(SelectedDeclaration::id).toList();
    }

    @ParameterizedTest(name = "bodies {0}")
    @ValueSource(booleans = {false, true})
    void aParameterSelectsItselfAndWhatItReaches(boolean bodies) throws IOException {
        // In its type, on its name, and just after its name (where a caret is): the
        // first move's to, and relay's next, which it flows to; not move's from,
        // adopt's home, or the other move's to.
        for (Analyzer.RewriteResult r : List.of(at("Sink<Cat> to)", bodies), at("Sink<Cat> to)", 5, bodies,
                List.of()), at("to) {", bodies), at("to) {", 2, bodies, List.of()))) {
            assertEquals(List.of("sel.Shelter#move(sel.Source,sel.Sink)#param1"), selected(r));
            assertEquals(List.of("to"), r.selected().stream().map(SelectedDeclaration::name).toList());
            assertTrue(r.selected().get(0).rewritable());
            assertEquals(List.of("12: Sink<Cat> -> Sink<? super Cat>", "14: Sink<Cat> -> Sink<? super Cat>"),
                    edits(r));
        }
    }

    @ParameterizedTest(name = "bodies {0}")
    @ValueSource(booleans = {false, true})
    void aReturnType(boolean bodies) throws IOException {
        Analyzer.RewriteResult r = at("Source<Cat> source", bodies);
        assertEquals(List.of("sel.Shelter#source(sel.Cat)#return"), selected(r));
        assertEquals(null, r.selected().get(0).name());
        assertEquals(List.of("15: Source<Cat> -> Source<? extends Cat>"), edits(r));
    }

    @ParameterizedTest(name = "bodies {0}")
    @ValueSource(booleans = {false, true})
    void aLocal(boolean bodies) throws IOException {
        // Its name selects it alone, not the parameter that flows to it; yours,
        // declared with it, changes with it (the influence graph links them). The
        // type they share selects both.
        Analyzer.RewriteResult r = at("mine =", bodies);
        assertEquals(List.of("sel.Shelter#local(sel.Source)#local:mine@16"), selected(r));
        assertEquals(List.of("16: Source<Cat> -> Source<? extends Cat>"), edits(r));

        r = at("Source<Cat> mine", bodies);
        assertEquals(List.of("sel.Shelter#local(sel.Source)#local:mine@16",
                "sel.Shelter#local(sel.Source)#local:yours@16"), selected(r));
        assertEquals(List.of("16: Source<Cat> -> Source<? extends Cat>"), edits(r));
    }

    @ParameterizedTest(name = "bodies {0}")
    @ValueSource(booleans = {false, true})
    void aPositionThatIsNoDeclarationSelectsNothing(boolean bodies) throws IOException {
        for (String text : List.of("times", "{ relay", "class Shelter", "move(Source<Cat> from, Sink<Cat> to) {")) {
            Analyzer.RewriteResult r = at(text, bodies);
            assertEquals(List.of(), r.selected(), text);
            assertEquals(List.of(), r.edits(), text);
        }
    }

    @ParameterizedTest(name = "bodies {0}")
    @ValueSource(booleans = {false, true})
    void aDeclarationThatIsNotRewritableSaysWhy(boolean bodies) throws IOException {
        Analyzer.RewriteResult r = at("Iterator<Cat> iterator", bodies);
        assertEquals(List.of("sel.Cats#iterator()#return"), selected(r));
        assertEquals("its value flows to java.lang.Iterable#iterator()#return, which can't change: it's declared "
                + "in the class library or the classpath", r.selected().get(0).whyNotRewritable());
        assertEquals(List.of(), r.edits());

        r = at("Sink<Cat> to)", 0, bodies, List.of("sel.Shelter.relay"));
        assertEquals("its value flows to sel.Shelter#relay(sel.Cat,sel.Sink)#param1, which can't change: it's "
                + "excluded", r.selected().get(0).whyNotRewritable());
        assertEquals(List.of(), r.edits());
    }

    @Test
    void aPositionInAnotherFileSelectsNothing() throws IOException {
        at("times", false); // writes the file
        AnalysisOptions options = AnalysisOptions.DEFAULT.withPosition(
                new SourcePosition(tmp.resolve("Other.java"), SOURCE.indexOf("Sink<Cat> to)")), List.of());
        Analyzer.RewriteResult r = new JdtAnalyzer().rewrite(
                new AnalysisRequest(List.of(file), List.of(), null, "8", options));
        assertEquals(List.of(), r.selected());
        assertEquals(List.of(), r.edits());
    }

    @Test
    void namesAndAPositionAreNotBoth() {
        assertThrows(IllegalArgumentException.class, () -> new AnalysisOptions(false, false, List.of("sel"),
                List.of(), new SourcePosition(Path.of("A.java"), 0)));
    }
}
