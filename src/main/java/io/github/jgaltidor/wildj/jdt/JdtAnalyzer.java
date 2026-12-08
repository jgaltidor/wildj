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
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.IBinding;
import org.eclipse.jdt.core.dom.ITypeBinding;

import io.github.jgaltidor.wildj.api.AnalysisCanceledException;
import io.github.jgaltidor.wildj.api.AnalysisOptions;
import io.github.jgaltidor.wildj.api.AnalysisRequest;
import io.github.jgaltidor.wildj.api.Analyzer;
import io.github.jgaltidor.wildj.api.DeclarationFilter;
import io.github.jgaltidor.wildj.api.SelectedDeclaration;
import io.github.jgaltidor.wildj.api.Edit;
import io.github.jgaltidor.wildj.api.InvalidRequestException;
import io.github.jgaltidor.wildj.api.Problem;
import io.github.jgaltidor.wildj.api.Progress;
import io.github.jgaltidor.wildj.api.Stats;
import io.github.jgaltidor.wildj.api.TypeVariances;
import io.github.jgaltidor.wildj.api.Variance;
import io.github.jgaltidor.wildj.influence.InfluenceGraph;
import io.github.jgaltidor.wildj.rewrite.Declaration;
import io.github.jgaltidor.wildj.rewrite.Rewrites;
import io.github.jgaltidor.wildj.rewrite.SafetyFacts;
import io.github.jgaltidor.wildj.stats.StatsCollector;
import io.github.jgaltidor.wildj.stats.StatsFacts;
import io.github.jgaltidor.wildj.variance.Bound;
import io.github.jgaltidor.wildj.variance.Solver;
import io.github.jgaltidor.wildj.variance.VExpr;

/**
 * The {@link Analyzer} on JDT: infers variances and rewrites declarations as
 * VarJ (the OOPSLA 2014 paper's tool) does: from signatures, or with
 * {@link AnalysisOptions#bodies()} also from how method bodies use their
 * parameters.
 *
 * <p>It reads the sources in one of two ways. The {@link Analyzer} methods
 * take an {@link AnalysisRequest} and parse its files with JDT in standalone
 * mode (no Eclipse workspace): what the command line does. The methods that
 * take {@link JdtSources} let the caller parse, as an IDE does with its own
 * compilation units. Both give the same results on the same sources.
 *
 * <p>It keeps no state between calls: one instance can serve any number of
 * requests. Each call parses the sources again.
 *
 * <p>Only the {@link Analyzer} methods and those that take {@link JdtSources}
 * are API. The other public members ({@link #candidates},
 * {@link #signatureBounds} and their types) are for wildj's tests and may
 * change.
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
    public RewriteResult rewrite(AnalysisRequest request, Progress progress) {
        return rewrite(sources(request), request.options(), progress);
    }

    /**
     * The edits that add or generalize wildcards in the caller's compilation
     * units; edits and compile errors name the files {@code sources} gives.
     *
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    public RewriteResult rewrite(JdtSources sources, AnalysisOptions options, Progress progress) {
        Candidates c = candidates(sources, options, call -> false, progress);
        Rewrites rewrites = c.rewrites(options.filter());
        List<Edit> edits = new ArrayList<>();
        for (Rewrites.Rewrite r : rewrites.rewrites(c.declarations())) {
            Declaration d = r.declaration();
            edits.add(new Edit(d.file(), d.offset(), d.length(), d.type().oldText(),
                    r.newText(), r.explanation()));
        }
        List<SelectedDeclaration> selected = new ArrayList<>();
        if (options.at() != null) {
            for (Declaration d : c.declarations()) {
                if (d.isAt(options.at())) {
                    selected.add(new SelectedDeclaration(d.file(), d.offset(), d.length(), d.id(), d.name(),
                            rewrites.whyNotRewritable(d.node())));
                }
            }
        }
        checkCanceled(progress);
        progress.worked(1);
        return new RewriteResult(edits, c.problems(), selected);
    }

    @Override
    public StatsResult stats(AnalysisRequest request, Progress progress) {
        return stats(sources(request), request.options(), progress);
    }

    /**
     * The paper's statistics for the caller's compilation units: every
     * declaration counts ({@code only} and {@code exclude} don't apply).
     *
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    public StatsResult stats(JdtSources sources, AnalysisOptions options, Progress progress) {
        long start = System.currentTimeMillis();
        Candidates c = candidates(sources, options, call -> false, progress);
        Stats stats = c.stats(System.currentTimeMillis() - start);
        checkCanceled(progress);
        progress.worked(1);
        return new StatsResult(stats, c.problems());
    }

    @Override
    public VarianceResult variances(AnalysisRequest request, List<String> typeNames, Progress progress) {
        return variances(sources(request), request.options(), typeNames, progress);
    }

    /**
     * The variances of the named types, looked up in the caller's compilation
     * units, then in their classpath and class library.
     *
     * @throws AnalysisCanceledException if {@code progress} is canceled
     */
    public VarianceResult variances(JdtSources sources, AnalysisOptions options, List<String> typeNames,
            Progress progress) {
        boolean bodies = options.bodies();
        Map<String, List<String>> keysByName = new LinkedHashMap<>();
        for (String name : typeNames) {
            keysByName.put(name, candidateKeys(name));
        }
        List<String> allKeys = keysByName.values().stream().flatMap(List::stream).distinct().toList();
        // Constraint generation needs bindings, so it runs inside JDT's callbacks; solving doesn't.
        PrivateThisUses privateThis = new PrivateThisUses();
        // With --bodies, the bounds need the method bodies' uses and the overrides,
        // collected as for rewriting.
        InfluenceGraph graph = new InfluenceGraph();
        InfluenceEdges influence = new InfluenceEdges(graph, t -> { }, call -> false, true);
        BodyUses uses = new BodyUses(influence);
        ConstraintSystem system = new ConstraintSystem(bodies
                ? new BodyBounds(privateThis, influence, graph, uses) : new SignatureBounds(privateThis));
        Map<String, ITypeBinding> byKey = new HashMap<>();
        Map<String, List<VExpr.DVar>> varsByKey = new HashMap<>();
        boolean[] finished = {false};
        Parsed parsed = parse(sources, allKeys, privateThis, progress, (unit, file) -> {
            if (bodies) {
                influence.scan(unit, file);
                uses.scan(unit);
            }
        }, (key, binding) -> {
            if (bodies && !finished[0]) {
                influence.finish(() -> checkCanceled(progress));
                finished[0] = true;
            }
            if (binding instanceof ITypeBinding type && !type.isRecovered()) {
                byKey.put(key, type);
                varsByKey.put(key, system.addType(type));
            }
        });
        checkCanceled(progress);
        progress.worked(1);
        Map<VExpr.Var, Variance> solution = Solver.solve(system.bounds());
        checkCanceled(progress);
        progress.worked(1);
        Map<String, TypeVariances> types = new HashMap<>();
        keysByName.forEach((name, keys) -> keys.stream().filter(byKey::containsKey).findFirst().ifPresent(key -> {
            ITypeBinding type = byKey.get(key);
            List<TypeVariances.Parameter> params = new ArrayList<>();
            for (VExpr.DVar var : varsByKey.get(key)) {
                params.add(new TypeVariances.Parameter(var.parameter(), solution.get(var)));
            }
            String typeName = SignatureBounds.name(type);
            if (!params.isEmpty()) {
                typeName += params.stream().map(TypeVariances.Parameter::name)
                        .collect(Collectors.joining(", ", "<", ">"));
            }
            types.put(name, new TypeVariances(typeName, params));
        }));
        progress.worked(1);
        return new VarianceResult(types, parsed.problems());
    }

    /**
     * The declarations with parameterized types and their generalized types
     * (Phase 4a: candidates, before influence analysis and the safety rules),
     * with the variances solved for the generic types they use and for every
     * generic type declared in the sources.
     *
     * @param declarations   in source order per file, files in request order
     * @param variances      the solution
     * @param typeParameters the type parameters of the generic types declared
     *                       in the sources, sorted by name
     */
    public record Candidates(List<Declaration> declarations, Map<VExpr.Var, Variance> variances,
            List<VExpr.DVar> typeParameters, InfluenceGraph graph, SafetyFacts facts, List<Problem> problems,
            Map<VExpr.Var, List<VExpr>> bounds, StatsFacts statsFacts) {

        /** A variable's solved variance (invariant for one not solved: VarJ's default). */
        public Variance variance(VExpr.Var var) {
            return variances.getOrDefault(var, Variance.INVARIANT);
        }

        /** The rewrite check and the rewrites, for these variances and this selection. */
        public Rewrites rewrites(DeclarationFilter filter) {
            return new Rewrites(declarations, graph.evaluate(this::variance), this::variance, facts, filter);
        }

        /** The paper's statistics and the per-item lines, for every declaration (no selection). */
        public Stats stats(long runningTime) {
            return StatsCollector.collect(statsFacts, declarations, rewrites(DeclarationFilter.ALL), this::variance,
                    bounds, runningTime);
        }
    }

    /** A call in a source file: the line of its name, and its method's name ({@code new} for a constructor). */
    public record CallSite(Path file, int line, String name) {
    }

    public Candidates candidates(AnalysisRequest request) {
        return candidates(request, call -> false);
    }

    /** The parser of input mode (a): the request's files, after checking its settings. */
    private JdtSources sources(AnalysisRequest request) {
        check(request);
        String sourceLevel = jdtVersion(request.sourceLevel());
        return new StandaloneSources(request.sourceFiles(), request.classpath(),
                ClassLibrary.of(request.jdk(), sourceLevel), sourceLevel);
    }

    /**
     * {@link #candidates(AnalysisRequest)}, treating some calls as unresolved,
     * as ExtendJ leaves calls it can't resolve: for comparing with VarJ only.
     */
    public Candidates candidates(AnalysisRequest request, java.util.function.Predicate<CallSite> unresolved) {
        return candidates(sources(request), request.options(), unresolved, Progress.NONE);
    }

    private Candidates candidates(JdtSources sources, AnalysisOptions options,
            java.util.function.Predicate<CallSite> unresolved, Progress progress) {
        PrivateThisUses privateThis = new PrivateThisUses();
        boolean bodies = options.bodies();
        List<Declaration> declarations = new ArrayList<>();
        List<ITypeBinding> generics = new ArrayList<>();
        List<VExpr.DVar> typeParameters = new ArrayList<>();
        StatsFacts statsFacts = new StatsFacts();
        InfluenceGraph graph = new InfluenceGraph();
        InfluenceEdges influence = new InfluenceEdges(graph, generics::add, unresolved, bodies);
        BodyUses uses = new BodyUses(influence);
        ConstraintSystem system = new ConstraintSystem(bodies ? new BodyBounds(privateThis, influence, graph, uses)
                : new SignatureBounds(privateThis));
        // Collect while the units arrive; build the constraints once all have been
        // scanned for private uses: JDT delivers requested bindings after every unit.
        Parsed parsed = parse(sources, List.of(BindingKey.createTypeBindingKey("java.lang.Object")), privateThis,
                progress, (unit, file) -> {
                    Declarations.scan(unit, file, declarations, generics::add, statsFacts);
                    influence.scan(unit, file);
                    if (bodies) {
                        uses.scan(unit);
                    }
                    unit.accept(new org.eclipse.jdt.core.dom.ASTVisitor() {
                        @Override
                        public boolean visit(org.eclipse.jdt.core.dom.TypeDeclaration node) {
                            ITypeBinding type = node.resolveBinding();
                            if (type != null && type.getTypeParameters().length > 0) {
                                generics.add(type);
                            }
                            return true;
                        }
                    });
                }, (key, binding) -> {
                    // The rest of the analysis runs in this one callback: check for a cancel often.
                    influence.finish(() -> checkCanceled(progress));
                    for (ITypeBinding generic : List.copyOf(generics)) {
                        checkCanceled(progress);
                        List<VExpr.DVar> vars = system.addType(generic);
                        if (generic.isFromSource() && !generic.isParameterizedType()) {
                            for (VExpr.DVar var : vars) {
                                if (!typeParameters.contains(var)) {
                                    typeParameters.add(var);
                                }
                            }
                        }
                    }
                    if (bodies) {
                        // The use-site variables of the method parameters in the sources.
                        for (InfluenceGraph.Node n : List.copyOf(graph.nodes().values())) {
                            if (n.fromSource()) {
                                for (InfluenceGraph.UseSite a : n.args()) {
                                    if (a.uvar() != null) {
                                        system.addUseSiteVariable(a.uvar());
                                    }
                                }
                            }
                        }
                    }
                });
        checkCanceled(progress);
        progress.worked(1);
        if (bodies) {
            declarations.replaceAll(d -> withUseSiteVariables(d, graph));
        }
        Map<VExpr.Var, Variance> solution = Solver.solve(system.bounds());
        checkCanceled(progress);
        progress.worked(1);
        typeParameters.sort(java.util.Comparator.comparing(VExpr.DVar::toString));
        return new Candidates(declarations, solution, typeParameters, graph, influence.facts(), parsed.problems(),
                system.bounds(), statsFacts);
    }

    /** A method parameter's declaration with its use-site variables, if its node has them. */
    private static Declaration withUseSiteVariables(Declaration d, InfluenceGraph graph) {
        InfluenceGraph.Node n = graph.nodes().get(d.node());
        if (n != null && !n.args().isEmpty() && n.args().get(0).uvar() != null
                && d.type() instanceof io.github.jgaltidor.wildj.rewrite.TypeTemplate.Parameterized p
                && p.dims() == 0) {
            return d.withType(p.withUseSiteVariables(d.node()));
        }
        return d;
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
        parse(sources(request), keys, privateThis, Progress.NONE, (unit, file) -> { }, (key, binding) -> {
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

    /** Called for each compilation unit, after the private-use scan of that unit. */
    private interface UnitHandler {
        void accept(CompilationUnit unit, Path file);
    }

    /** The work an analysis reports: one unit per compilation unit, and one per step after them. */
    private static final int STEPS = 3;

    private static void checkCanceled(Progress progress) {
        if (progress.isCanceled()) {
            throw new AnalysisCanceledException();
        }
    }

    /**
     * Parses the sources with bindings. JDT delivers every compilation unit
     * before the requested bindings, so {@code privateThis} has scanned all
     * the sources when {@code onBinding} runs. Bindings are used inside the
     * callbacks: once the parse returns, JDT may not resolve more of them.
     */
    private Parsed parse(JdtSources sources, List<String> bindingKeys, PrivateThisUses privateThis,
            Progress progress, UnitHandler onUnit, BindingHandler onBinding) {
        progress.begin("Inferring wildcards", sources.size() + STEPS);
        checkCanceled(progress);
        List<Problem> problems = new ArrayList<>();
        sources.parse(bindingKeys.toArray(String[]::new), new JdtSources.Requestor() {
            @Override
            public void acceptAST(CompilationUnit unit, Path file) {
                checkCanceled(progress);
                progress.subTask(file.toString());
                for (IProblem problem : unit.getProblems()) {
                    if (problem.isError()) {
                        problems.add(new Problem(file, problem.getSourceLineNumber(), problem.getMessage()));
                    }
                }
                if (privateThis != null) {
                    privateThis.scan(unit);
                }
                onUnit.accept(unit, file);
                progress.worked(1);
            }

            @Override
            public void acceptBinding(String bindingKey, IBinding binding) {
                checkCanceled(progress);
                if (binding != null) {
                    onBinding.accept(bindingKey, binding);
                }
            }
        });
        checkCanceled(progress);
        problems.sort(Comparator.comparing((Problem p) -> p.file().toString()).thenComparingInt(Problem::line)
                .thenComparing(Problem::message));
        return new Parsed(problems);
    }
}
