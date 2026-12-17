package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtType;

/**
 * A replayable justification of equivalence: the steps that turn the original program and the
 * refactored program into the same program (up to alpha-renaming).
 *
 * <p>{@link #check} replays the certificate from the source texts alone. It parses each program
 * again and, for every step, asks the step's rule for the steps applicable now, which re-checks all
 * of the rule's conditions on the current program, and applies the recorded one. It then compares
 * the two results with the same comparator and second opinion as the other Stage 1 rules. Replay
 * confirms that the recorded sequence is valid; it uses the same rule implementations as the
 * search, so it does not show that those implementations are correct (see {@code
 * docs/soundness.md}, trusted assumptions).
 */
record Certificate(List<Choice> original, List<Choice> refactored) {

  /** Which list of a rule a step comes from. */
  enum Kind {
    /** {@link RewriteRule#steps}. */
    STEP,
    /** {@link RewriteRule#normalizingSteps}. */
    NORMALIZE
  }

  /**
   * One step: the rule, the list it is in, its position in that list, and its description, which
   * must match when the step is replayed.
   */
  record Choice(String ruleId, Kind kind, int index, String description) {
    @Override
    public String toString() {
      return ruleId + ": " + description;
    }
  }

  /** A step that cannot be replayed: the rule no longer offers it. */
  static final class ReplayFailure extends Exception {
    private static final long serialVersionUID = 1L;

    ReplayFailure(String message) {
      super(message);
    }
  }

  Certificate {
    original = List.copyOf(original);
    refactored = List.copyOf(refactored);
  }

  int size() {
    return original.size() + refactored.size();
  }

  /**
   * Replays the certificate and compares the results.
   *
   * @return empty if the two programs end equal; otherwise why not
   */
  static @Nullable String check(
      String originalSource, String refactoredSource, Certificate certificate) {
    CtCompilationUnit left;
    CtCompilationUnit right;
    try {
      left = replay(originalSource, certificate.original());
      right = replay(refactoredSource, certificate.refactored());
    } catch (SpoonParser.ParseFailure | ReplayFailure e) {
      return "replay failed: " + e.getMessage();
    }
    try {
      AlphaRenamer.canonicalize(left);
      AlphaRenamer.canonicalize(right);
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return "replay ended in an unresolved binding: " + e.getMessage();
    }
    var difference = StructuralComparator.firstDifference(left, right);
    if (difference.isPresent()) {
      return "replayed programs differ: " + difference.get();
    }
    if (!AlphaRenamingCheck.spoonEqualsAgrees(left, right)) {
      return "Spoon's structural equality disagrees with the comparator";
    }
    return null;
  }

  /** Parses {@code source} and applies {@code choices} in order. */
  static CtCompilationUnit replay(String source, List<Choice> choices)
      throws SpoonParser.ParseFailure, ReplayFailure {
    CtCompilationUnit unit = SpoonParser.parse(source).unit();
    for (Choice choice : choices) {
      apply(unit, choice);
    }
    return unit;
  }

  /** Applies one recorded step to {@code unit}, after the rule has re-checked it. */
  static void apply(CtCompilationUnit unit, Choice choice) throws ReplayFailure {
    RewriteRule rule = null;
    for (RewriteRule candidate : RewriteRules.all()) {
      if (candidate.id().equals(choice.ruleId())) {
        rule = candidate;
      }
    }
    if (rule == null) {
      throw new ReplayFailure("unknown rule " + choice.ruleId());
    }
    List<RewriteStep> steps =
        choice.kind() == Kind.NORMALIZE ? rule.normalizingSteps(unit) : rule.steps(unit);
    if (choice.index() < 0 || choice.index() >= steps.size()) {
      throw new ReplayFailure("step " + choice + " is no longer applicable");
    }
    RewriteStep step = steps.get(choice.index());
    if (!step.description().equals(choice.description())) {
      throw new ReplayFailure(
          "step " + choice + " does not match the applicable step: " + step.description());
    }
    step.apply();
  }

  /** The printed program, used to recognize states that were already seen. */
  static String print(CtCompilationUnit unit) {
    List<String> types = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      types.add(type.toString());
    }
    return String.join("\n", types);
  }
}
