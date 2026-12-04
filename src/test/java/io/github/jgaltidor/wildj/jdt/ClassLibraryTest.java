package io.github.jgaltidor.wildj.jdt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClassLibraryTest {

    @TempDir
    Path tmp;

    @Test
    void noPathMeansTheRunningJdk() {
        assertTrue(ClassLibrary.of(null, "11").useRunningJdk());
    }

    @Test
    void modularJdkHomeIsItsJrtFsJar() {
        Path home = Path.of(System.getProperty("java.home"));
        ClassLibrary library = ClassLibrary.of(home, "11");
        assertEquals(List.of(home.resolve("lib/jrt-fs.jar").toString()), library.entries());
        assertFalse(library.useRunningJdk());
    }

    @Test
    void jdk8HomeIsItsRtJar() throws IOException {
        Path rt = tmp.resolve("jre/lib/rt.jar");
        Files.createDirectories(rt.getParent());
        Files.createFile(rt);
        assertEquals(List.of(rt.toString()), ClassLibrary.of(tmp, "1.7").entries());
        assertThrows(IllegalArgumentException.class, () -> ClassLibrary.of(tmp, "11"));
    }

    @Test
    void jarOnlyAtSourceLevel8OrLower() throws IOException {
        Path jar = Files.createFile(tmp.resolve("rt.jar"));
        assertEquals(List.of(jar.toString()), ClassLibrary.of(jar, "8").entries());
        assertEquals(List.of(jar.toString()), ClassLibrary.of(jar, "1.7").entries());
        assertThrows(IllegalArgumentException.class, () -> ClassLibrary.of(jar, "9"));
    }

    @Test
    void directoryThatIsntAJdk() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ClassLibrary.of(tmp, "11"));
        assertTrue(e.getMessage().contains("isn't a JDK home"), e.getMessage());
    }

    @Test
    void majorVersions() {
        assertEquals(7, ClassLibrary.majorVersion("1.7"));
        assertEquals(7, ClassLibrary.majorVersion("7"));
        assertEquals(21, ClassLibrary.majorVersion("21"));
    }
}
