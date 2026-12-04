package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The class library JDT resolves JDK classes from: the JDK running wildj, a
 * JDK home, or a jar such as JDK 7's rt.jar.
 *
 * <p>JDT reads a jar like rt.jar only at source level 8 or lower; from 9 on,
 * {@code ASTParser} needs a modular JDK (it throws "Missing system library"
 * otherwise). A JDK 9+ home is given to JDT as its {@code lib/jrt-fs.jar}, and
 * a JDK 8 or older home as its rt.jar.
 *
 * @param entries       classpath entries for the library (empty for the
 *                      running JDK)
 * @param useRunningJdk whether JDT should use the JDK running wildj
 */
public record ClassLibrary(List<String> entries, boolean useRunningJdk) {

    /** The JDK running wildj. */
    public static final ClassLibrary RUNNING_JDK = new ClassLibrary(List.of(), true);

    /**
     * The class library for {@code --jdk PATH}: a JDK home or a jar.
     *
     * @param jdk         the path given, or null for the running JDK
     * @param sourceLevel the Java version of the sources, such as "1.7" or "11"
     * @throws IllegalArgumentException with a message for the user, if the path
     *         isn't a JDK home or a jar, or is a jar and the source level is 9
     *         or later
     */
    public static ClassLibrary of(Path jdk, String sourceLevel) {
        if (jdk == null) {
            return RUNNING_JDK;
        }
        if (Files.isRegularFile(jdk)) {
            return jar(jdk, sourceLevel);
        }
        if (!Files.isDirectory(jdk)) {
            throw new IllegalArgumentException("no such file or directory: " + jdk);
        }
        Path jrt = jdk.resolve("lib/jrt-fs.jar");
        if (Files.isRegularFile(jrt)) {
            return new ClassLibrary(List.of(jrt.toString()), false);
        }
        for (String rtJar : List.of("jre/lib/rt.jar", "lib/rt.jar")) {
            Path rt = jdk.resolve(rtJar);
            if (Files.isRegularFile(rt)) {
                return jar(rt, sourceLevel);
            }
        }
        throw new IllegalArgumentException(jdk + " isn't a JDK home (it has no lib/jrt-fs.jar or jre/lib/rt.jar)");
    }

    private static ClassLibrary jar(Path jar, String sourceLevel) {
        if (!jar.toString().endsWith(".jar")) {
            throw new IllegalArgumentException(jar + " is neither a JDK home nor a jar");
        }
        if (majorVersion(sourceLevel) > 8) {
            throw new IllegalArgumentException("a jar like " + jar.getFileName()
                    + " works only with --source 8 or lower; for --source " + sourceLevel
                    + ", give a JDK home");
        }
        return new ClassLibrary(List.of(jar.toString()), false);
    }

    /** 7 for "1.7" or "7", 11 for "11". */
    static int majorVersion(String sourceLevel) {
        String level = sourceLevel.startsWith("1.") ? sourceLevel.substring(2) : sourceLevel;
        try {
            return Integer.parseInt(level);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a Java version: " + sourceLevel);
        }
    }
}
