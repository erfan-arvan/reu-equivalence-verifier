package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.eclipse.jdt.core.compiler.CategorizedProblem;
import org.eclipse.jdt.core.compiler.IProblem;
import spoon.Launcher;
import spoon.SpoonException;
import spoon.compiler.Environment;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.support.compiler.VirtualFile;
import spoon.support.compiler.jdt.JDTBasedSpoonCompiler;

/**
 * Builds a Spoon model for one source text, without a project class path.
 *
 * <p>Spoon's no-classpath mode keeps going after compile errors. That is convenient but unsafe for
 * a verifier: a recovered parse can drop code. This parser therefore rejects every compiler error
 * except those that only mean "a dependency is not on the class path" ({@link
 * #TOLERATED_PROBLEMS}). Under those, the affected names stay unresolved in both programs and must
 * still match structurally, so they cannot make different programs look equal.
 *
 * <p>Input may be a whole compilation unit or a bare member (e.g. one method). A bare member is
 * wrapped in a synthetic class; {@link Parsed#wrapped()} records this so that a snippet is never
 * compared with a full file.
 */
final class SpoonParser {

  static final String WRAPPER_CLASS = "__reu_Snippet";

  /** Compiler problems caused only by missing dependencies; see the class comment. */
  static final Set<Integer> TOLERATED_PROBLEMS =
      Set.of(
          IProblem.UndefinedType,
          IProblem.UndefinedName,
          IProblem.ImportNotFound,
          IProblem.UndefinedMethod,
          IProblem.UndefinedField,
          IProblem.UndefinedConstructor,
          IProblem.IsClassPathCorrect,
          IProblem.IsClassPathCorrectWithReferencingType,
          IProblem.MissingTypeInMethod,
          IProblem.MissingTypeInConstructor,
          IProblem.HierarchyHasProblems,
          IProblem.UnresolvedVariable,
          IProblem.PublicClassMustMatchFileName);

  private SpoonParser() {}

  /** A successfully built model. */
  record Parsed(CtCompilationUnit unit, boolean wrapped) {}

  /** Why a source text was rejected. */
  static final class ParseFailure extends Exception {
    private static final long serialVersionUID = 1L;

    ParseFailure(String message) {
      super(message);
    }
  }

  static Parsed parse(String source) throws ParseFailure {
    if (source.isBlank()) {
      throw new ParseFailure("empty source");
    }
    Attempted asUnit = build(source);
    CtCompilationUnit unit = asUnit.clean();
    if (unit != null) {
      return new Parsed(unit, false);
    }
    // One line, so reported line numbers stay those of the input.
    Attempted asMember = build("class " + WRAPPER_CLASS + " { " + source + "\n}\n");
    CtCompilationUnit member = asMember.clean();
    if (member != null) {
      return new Parsed(member, true);
    }
    throw new ParseFailure(asUnit.errors.isEmpty() ? "no compilation unit" : asUnit.errors.get(0));
  }

  private record Attempted(@Nullable CtCompilationUnit unit, List<String> errors) {
    /** The unit, if it built without disallowed errors. */
    @Nullable CtCompilationUnit clean() {
      return errors.isEmpty() ? unit : null;
    }
  }

  private static Attempted build(String source) {
    Launcher launcher = new Launcher();
    Environment env = launcher.getEnvironment();
    env.setNoClasspath(true);
    env.setCommentEnabled(false);
    env.setAutoImports(false);
    env.setComplianceLevel(21);
    env.setShouldCompile(false);
    env.setLevel("OFF");
    launcher.addInputResource(new VirtualFile(source, "Subject.java"));
    try {
      launcher.buildModel();
    } catch (SpoonException e) {
      return new Attempted(null, List.of("model building failed: " + e.getMessage()));
    }

    List<String> errors = new ArrayList<>();
    if (launcher.getModelBuilder() instanceof JDTBasedSpoonCompiler compiler) {
      for (CategorizedProblem problem : compiler.getProblems()) {
        if (problem != null && problem.isError() && !TOLERATED_PROBLEMS.contains(problem.getID())) {
          errors.add("line " + problem.getSourceLineNumber() + ": " + problem.getMessage());
        }
      }
    } else {
      errors.add("unexpected Spoon model builder; cannot inspect compiler problems");
    }

    Collection<? extends CtCompilationUnit> units =
        launcher.getFactory().CompilationUnit().getMap().values();
    if (units.size() != 1) {
      errors.add("expected one compilation unit, found " + units.size());
      return new Attempted(null, errors);
    }
    CtCompilationUnit unit = units.iterator().next();
    if (unit.getDeclaredTypes().isEmpty()) {
      errors.add("no type declaration found");
    }
    return new Attempted(unit, errors);
  }
}
