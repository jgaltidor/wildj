package org.extendj.ast;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.beust.jcommander.JCommander;
import com.beust.jcommander.Parameter;


import ui.BaseCLParser;

/**
 * Writes VarJ's influence graph for a library, as an oracle for wildj. Built
 * and run against VarJ's jars by varj-flows.sh. Run like InferStats (the same
 * analysis options and the same declarations as its --details), it writes,
 * sorted:
 *
 *   node  <TAB> id <TAB> useful|useless <TAB> number of nodes it reaches
 *   edge  <TAB> id <TAB> successor id
 *
 *   unresolved <TAB> source file <TAB> line <TAB> method name, or "new" for a constructor
 *
 * one node line per declaration with a parameterized type in the sources
 * (VarJ's isPDecl), one edge line per succ() edge of every node reachable
 * from them, and one unresolved line per call in the sources that ExtendJ
 * couldn't resolve (UnresolvedCalls.jrag: such calls have no edges, while
 * JDT resolves them). IDs are Details.jrag's declId; a node from the class
 * library is marked with a "binary:" prefix. Source files are relative to
 * the source path given.
 *
 * In VarJ's package because InfluenceNode is package-private there.
 */
public class VarjFlows extends BaseCLParser {

	@Parameter(description = "SOURCE_PATH")
	List<String> paths = new ArrayList<String>();

	@Parameter(names = {"-o"}, required = true, description = "output file")
	String output;

	public static void main(String[] args) throws IOException {
		VarjFlows cli = new VarjFlows();
		cli.setJCommander(new JCommander(cli)).parseArgs(args);
		// AnalysisSettings.compile() without its last step, evaluateInPhases():
		// the ambiguous calls must be fixed before the analysis runs.
		AnalysisSettings settings = cli.buildAnalysisSettings(cli.paths);
		ASTNode.setSettings(settings);
		VarFrontend frontend = new VarFrontend();
		VarFrontend.compile(frontend, settings.createCompilerArgs().toArray(new String[0]));
		Program program = frontend.getProgram();
		List<String> lines = new ArrayList<String>();
		for (CompilationUnit unit : ASTUtils.getDefaultProgramQuery().getSrcCompilationUnits(program)) {
			fixAmbiguousCalls(unit, unit, cli.paths.get(0), lines);
		}
		program.evaluateInPhases();
		List<InfluenceNode> roots = new ArrayList<InfluenceNode>();
		for (TypeDecl type : ASTUtils.getDefaultProgramQuery().getTypes(program)) {
			if (type.isClassDecl() || type.isInterfaceDecl()) {
				collect(type, roots);
			}
		}
		Set<InfluenceNode> seen = Collections.newSetFromMap(new java.util.IdentityHashMap<InfluenceNode, Boolean>());
		List<InfluenceNode> work = new ArrayList<InfluenceNode>();
		for (InfluenceNode n : roots) {
			lines.add("node\t" + id(n) + "\t" + (n.isUseful() ? "useful" : "useless") + "\t"
				+ n.reachableINodes().size());
			if (seen.add(n)) {
				work.add(n);
			}
		}
		while (!work.isEmpty()) {
			InfluenceNode n = work.remove(work.size() - 1);
			for (InfluenceNode s : n.succ()) {
				lines.add("edge\t" + id(n) + "\t" + id(s));
				if (seen.add(s)) {
					work.add(s);
				}
			}
		}
		for (CompilationUnit unit : ASTUtils.getDefaultProgramQuery().getSrcCompilationUnits(program)) {
			unresolved(unit, unit, cli.paths.get(0), lines);
		}
		Collections.sort(lines);
		Files.write(Paths.get(cli.output), lines);
		long unresolved = lines.stream().filter(l -> l.startsWith("unresolved")).count();
		long ambiguous = lines.stream().filter(l -> l.startsWith("ambiguous")).count();
		System.out.println(roots.size() + " nodes, " + seen.size() + " reached, "
			+ (lines.size() - roots.size() - unresolved - ambiguous) + " edges, " + unresolved
			+ " unresolved calls, " + ambiguous + " ambiguous calls -> " + cli.output);
	}

	/** As Details.jrag's collectDeclDetails: the declarations InferStats counts. */
	static void collect(ASTNode<?> node, List<InfluenceNode> out) {
		if (node instanceof InfluenceNode && node.isPDecl()) {
			out.add((InfluenceNode) node);
		}
		for (int i = 0; i < node.getNumChild(); i++) {
			if (node.getChild(i).countedInEnclosingType()) {
				collect(node.getChild(i), out);
			}
		}
	}

	/** Calls ExtendJ couldn't resolve, as UnresolvedCalls.jrag finds them. */
	/**
	 * Makes ExtendJ's choice among equally specific abstract methods
	 * deterministic. A call on a type variable whose bound inherits the same
	 * abstract method from two superinterfaces (Field<F> extends Ring<F>,
	 * GroupMultiplicative<F>; both declare times) resolves to one of them, the
	 * first that TypeVariable.memberMethods iterates; that's a HashSet of
	 * MethodDecls, ordered by identity hash codes, so the choice, and VarJ's
	 * edges from the call, change from run to run. Before the analysis, this
	 * sets such a call's decl() to the first candidate in the order of the
	 * bounds and of each bound's own (ordered) memberMethods: for Field, Ring's
	 * times, as JDT chooses. One "ambiguous" line per such call.
	 */
	static void fixAmbiguousCalls(ASTNode<?> node, CompilationUnit unit, String root, List<String> out) {
		if (node instanceof MethodAccess) {
			MethodAccess call = (MethodAccess) node;
			TypeDecl target = call.isQualified() ? call.qualifier().type() : null;
			if (target instanceof TypeVariable && call.decls().size() > 1) {
				Set<MethodDecl> candidates = new java.util.HashSet<MethodDecl>();
				for (MethodDecl m : call.decls()) {
					candidates.add(m);
				}
				MethodDecl chosen = null;
				TypeVariable tv = (TypeVariable) target;
				for (int i = 0; i < tv.getNumTypeBound() && chosen == null; i++) {
					for (MethodDecl m : tv.getTypeBound(i).type().memberMethods(call.name())) {
						if (candidates.contains(m)) {
							chosen = m;
							break;
						}
					}
				}
				if (chosen != null && call.decl() != call.unknownMethod()) {
					call.decl_value = chosen;
					call.decl_computed = true;
					out.add("ambiguous\t" + file(root, unit) + "\t" + line(call) + "\t" + call.name() + "\t"
						+ id(chosen));
				}
			}
		}
		for (int i = 0; i < node.getNumChild(); i++) {
			fixAmbiguousCalls(node.getChild(i), unit, root, out);
		}
	}

	static String file(String root, CompilationUnit unit) {
		return Paths.get(root).toAbsolutePath().normalize()
			.relativize(Paths.get(unit.pathName()).toAbsolutePath().normalize()).toString();
	}

	/** ExtendJ gives no position to a call its name resolution rewrote: use the nearest enclosing node that has one. */
	static int line(ASTNode<?> node) {
		ASTNode<?> positioned = node;
		while (positioned.getStart() == 0 && positioned.getParent() != null) {
			positioned = positioned.getParent();
		}
		return ASTNode.getLine(positioned.getStart());
	}

	static void unresolved(ASTNode<?> node, CompilationUnit unit, String root, List<String> out) {
		String name = null;
		if (node instanceof MethodAccess && ((MethodAccess) node).decl() instanceof UnknownMethodDecl) {
			name = ((MethodAccess) node).name();
		} else if (node instanceof ClassInstanceExpr
				&& ((ClassInstanceExpr) node).decl() == ((ClassInstanceExpr) node).unknownConstructor()) {
			name = "new";
		} else if (node instanceof ConstructorAccess
				&& ((ConstructorAccess) node).decl() == ((ConstructorAccess) node).unknownConstructor()) {
			name = "new";
		}
		if (name != null) {
			out.add("unresolved\t" + file(root, unit) + "\t" + line(node) + "\t" + name);
		}
		for (int i = 0; i < node.getNumChild(); i++) {
			unresolved(node.getChild(i), unit, root, out);
		}
	}

	static String id(MethodDecl m) {
		return m.hostType().fullName() + "#" + m.signature();
	}

	static String id(InfluenceNode n) {
		return (n.isFromSource() ? "" : "binary:") + n.declId();
	}
}
