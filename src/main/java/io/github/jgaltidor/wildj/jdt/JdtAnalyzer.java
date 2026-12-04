package io.github.jgaltidor.wildj.jdt;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.eclipse.jdt.core.BindingKey;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.FileASTRequestor;
import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;

import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.InvalidRequestException;
import io.github.jgaltidor.wildj.api.Problem;
import io.github.jgaltidor.wildj.api.TypeVariances;
import io.github.jgaltidor.wildj.variance.Bound;

/**
 * The analysis on JDT: parses the sources with bindings in standalone mode.
 * For now it only reports compile errors and looks up types; it finds no
 * rewrites and infers no variances until the solver and the constraint
 * generation are ported (roadmap, "Repo 2", phases 2-4).
 */
public final class JdtAnalyzer implements Analyzer {

    @Override
    public void check(AnalysisRequest request) {
        try {
            ClassLibrary.of(request.jdk(), jdtVersion(request.sourceLevel()));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException(e.getMessage());
        }
    }

    /**
     * The source level as JDT names it ("1.7" for 7, "11" for 11).
     *
     * @throws IllegalArgumentException if JDT doesn't support it
     */
    static String jdtVersion(String sourceLevel) {
        int major = ClassLibrary.majorVersion(sourceLevel);
        String version = major <= 8 ? "1." + major : Integer.toString(major);
        if (!JavaCore.getAllVersions().contains(version)) {
            throw new IllegalArgumentException("--source " + sourceLevel + " isn't supported; the latest Java "
                    + "version JDT supports is " + JavaCore.latestSupportedJavaVersion());
        }
        return version;
    }

    @Override
    public RewriteResult rewrite(AnalysisRequest request) {
        Parsed parsed = parse(request, List.of(), (key, binding) -> { });
        return new RewriteResult(List.of(), parsed.problems());
    }

    @Override
    public VarianceResult variances(AnalysisRequest request, List<String> typeNames) {
        Map<String, List<String>> keysByName = new LinkedHashMap<>();
        for (String name : typeNames) {
            keysByName.put(name, candidateKeys(name));
        }
        List<String> allKeys = keysByName.values().stream().flatMap(List::stream).distinct().toList();
        Map<String, TypeVariances> byKey = new HashMap<>();
        Parsed parsed = parse(request, allKeys, (key, binding) -> {
            if (binding instanceof ITypeBinding type && !type.isRecovered()) {
                byKey.put(key, typeVariances(type));
            }
        });
        Map<String, TypeVariances> types = new HashMap<>();
        keysByName.forEach((name, keys) -> keys.stream().map(byKey::get).filter(t -> t != null).findFirst()
                .ifPresent(t -> types.put(name, t)));
        return new VarianceResult(types, parsed.problems());
    }

    /**
     * The signature-only bounds on the type parameters of the named generic
     * types (Phase 2's spike; the solver will use them). A name not found, or
     * not generic, adds nothing.
     */
    public List<Bound> signatureBounds(AnalysisRequest request, List<String> typeNames) {
        List<String> keys = typeNames.stream().flatMap(n -> candidateKeys(n).stream()).distinct().toList();
        PrivateThisUses privateThis = new PrivateThisUses();
        Map<String, ITypeBinding> found = new HashMap<>();
        Map<String, List<Bound>> boundsByType = new LinkedHashMap<>();
        parse(request, keys, privateThis, (key, binding) -> {
            if (binding instanceof ITypeBinding type && !type.isRecovered()) {
                String name = SignatureBounds.name(type);
                // The same type may be found under several candidate keys.
                if (found.putIfAbsent(name, type) == null) {
                    boundsByType.put(name, new SignatureBounds(privateThis).bounds(type));
                }
            }
        });
        return boundsByType.values().stream().flatMap(List::stream).toList();
    }

    private static TypeVariances typeVariances(ITypeBinding type) {
        ITypeBinding[] params = type.getTypeParameters();
        String name = type.getErasure().getQualifiedName();
        if (params.length > 0) {
            name += Arrays.stream(params).map(ITypeBinding::getName).collect(Collectors.joining(",", "<", ">"));
        }
        // No variances until the solver is ported.
        return new TypeVariances(name,
                Arrays.stream(params).map(p -> new TypeVariances.Parameter(p.getName(), null)).toList());
    }

    /**
     * Binding keys for a type name whose nested types are separated by dots:
     * the longest package name first, so java.util.Map.Entry tries
     * java/util/Map/Entry, then java/util/Map$Entry, and so on.
     */
    static List<String> candidateKeys(String name) {
        List<String> parts = Arrays.asList(name.split("\\."));
        List<String> keys = new ArrayList<>();
        for (int i = parts.size() - 1; i >= 0; i--) {
            String pkg = String.join(".", parts.subList(0, i));
            String binaryName = (pkg.isEmpty() ? "" : pkg + ".") + String.join("$", parts.subList(i, parts.size()));
            keys.add(BindingKey.createTypeBindingKey(binaryName));
        }
        return keys;
    }

    private record Parsed(List<Problem> problems) {
    }

    /** Called for each requested binding while JDT's environment is still open. */
    private interface BindingHandler {
        void accept(String key, IBinding binding);
    }

    private Parsed parse(AnalysisRequest request, List<String> bindingKeys, BindingHandler onBinding) {
        return parse(request, bindingKeys, null, onBinding);
    }

    /**
     * Parses the sources with bindings. JDT delivers every compilation unit
     * before the requested bindings, so {@code privateThis} has scanned all
     * the sources when {@code onBinding} runs. Bindings are used inside the
     * callbacks: once createASTs returns, JDT may not resolve more of them.
     */
    private Parsed parse(AnalysisRequest request, List<String> bindingKeys, PrivateThisUses privateThis,
            BindingHandler onBinding) {
        check(request);
        String sourceLevel = jdtVersion(request.sourceLevel());
        ClassLibrary library = ClassLibrary.of(request.jdk(), sourceLevel);
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setResolveBindings(true);
        parser.setBindingsRecovery(true);
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(sourceLevel, options);
        parser.setCompilerOptions(options);
        List<String> classpath = new ArrayList<>(library.entries());
        request.classpath().forEach(p -> classpath.add(p.toString()));
        parser.setEnvironment(classpath.toArray(String[]::new), new String[0], null, library.useRunningJdk());

        String[] paths = request.sourceFiles().stream().map(p -> p.toAbsolutePath().toString())
                .toArray(String[]::new);
        Map<String, Path> givenPaths = new HashMap<>();
        for (Path file : request.sourceFiles()) {
            givenPaths.put(file.toAbsolutePath().toString(), file);
        }
        String[] encodings = new String[paths.length];
        Arrays.fill(encodings, "UTF-8");

        List<Problem> problems = new ArrayList<>();
        parser.createASTs(paths, encodings, bindingKeys.toArray(String[]::new), new FileASTRequestor() {
            @Override
            public void acceptAST(String sourceFilePath, CompilationUnit unit) {
                Path file = givenPaths.getOrDefault(sourceFilePath, Path.of(sourceFilePath));
                for (IProblem problem : unit.getProblems()) {
                    if (problem.isError()) {
                        problems.add(new Problem(file, problem.getSourceLineNumber(), problem.getMessage()));
                    }
                }
                if (privateThis != null) {
                    privateThis.scan(unit);
                }
            }

            @Override
            public void acceptBinding(String bindingKey, IBinding binding) {
                if (binding != null) {
                    onBinding.accept(bindingKey, binding);
                }
            }
        }, null);
        problems.sort(Comparator.comparing((Problem p) -> p.file().toString()).thenComparingInt(Problem::line)
                .thenComparing(Problem::message));
        return new Parsed(problems);
    }
}
