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
 * compared with a full file. The wrapper has no supertype, so an {@code @Override} on a wrapped
 * method is an error of the wrapper, not of the input: the class the method came from is unknown.
 * That one error is tolerated for methods declared directly in the wrapper ({@link
 * #overridesInWrapper}). {@code @Override} has no run-time effect, and the annotation stays in the
 * model, where it is compared like any other.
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

  /** "Method must override", which a wrapped method cannot satisfy; see the class comment. */
  static final Set<Integer> OVERRIDE_PROBLEMS =
      Set.of(IProblem.MethodMustOverrideOrImplement, IProblem.MethodMustOverride);

  /**
   * Problems that mean the compiler read the input as the members of an implicitly declared class
   * (a Java 25 feature): the input is a bare member, so the wrapped attempt's error is the one to
   * report.
   */
  private static final Set<Integer> IMPLICIT_CLASS_PROBLEMS =
      Set.of(IProblem.FeatureNotSupported, IProblem.ImplicitClassMissingMainMethod);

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
    Attempted asUnit = build(source, false);
    CtCompilationUnit unit = asUnit.clean();
    if (unit != null) {
      return new Parsed(unit, false);
    }
    // One line, so reported line numbers stay those of the input.
    Attempted asMember = build("class " + WRAPPER_CLASS + " { " + source + "\n}\n", true);
    CtCompilationUnit member = asMember.clean();
    if (member != null) {
      return new Parsed(member, true);
    }
    Attempted reported = asUnit.readAsMembers && !asMember.errors.isEmpty() ? asMember : asUnit;
    throw new ParseFailure(
        reported.errors.isEmpty() ? "no compilation unit" : reported.errors.get(0));
  }

  /**
   * True if {@code problem} is an {@code @Override} error on a method declared directly in the
   * wrapper class. The problem's last argument is the declaring type's name; a nested type's name
   * is qualified ({@code __reu_Snippet.A}), so its errors are not matched.
   */
  static boolean overridesInWrapper(CategorizedProblem problem) {
    String[] arguments = problem.getArguments();
    return OVERRIDE_PROBLEMS.contains(problem.getID())
        && arguments != null
        && arguments.length > 0
        && WRAPPER_CLASS.equals(arguments[arguments.length - 1]);
  }

  /**
   * One attempt to build a model. {@code readAsMembers} is true if the compiler read the input as
   * the members of an implicitly declared class.
   */
  private record Attempted(
      @Nullable CtCompilationUnit unit, List<String> errors, boolean readAsMembers) {
    /** The unit, if it built without disallowed errors. */
    @Nullable CtCompilationUnit clean() {
      return errors.isEmpty() ? unit : null;
    }
  }

  private static Attempted build(String source, boolean wrapped) {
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
      return new Attempted(null, List.of("model building failed: " + e.getMessage()), false);
    }

    List<String> errors = new ArrayList<>();
    boolean readAsMembers = false;
    if (launcher.getModelBuilder() instanceof JDTBasedSpoonCompiler compiler) {
      for (CategorizedProblem problem : compiler.getProblems()) {
        if (problem == null || !problem.isError()) {
          continue;
        }
        readAsMembers |= IMPLICIT_CLASS_PROBLEMS.contains(problem.getID());
        if (!TOLERATED_PROBLEMS.contains(problem.getID())
            && !(wrapped && overridesInWrapper(problem))) {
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
      return new Attempted(null, errors, readAsMembers);
    }
    CtCompilationUnit unit = units.iterator().next();
    if (unit.getDeclaredTypes().isEmpty()) {
      errors.add("no type declaration found");
    }
    return new Attempted(unit, errors, readAsMembers);
  }
}
