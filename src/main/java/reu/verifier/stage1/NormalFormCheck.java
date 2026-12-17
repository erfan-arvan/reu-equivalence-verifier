package reu.verifier.stage1;

import java.util.Optional;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.declaration.CtCompilationUnit;

/**
 * The shared work of the stage-1 rules that rewrite programs: each program is normalized on its own
 * by one {@link Rule}, and the results are compared structurally. If N(P) and N(Q) are equal, then
 * P is equivalent to N(P) = N(Q), which is equivalent to Q: soundness reduces to each rewriting
 * step preserving behavior and to the comparison not equating different models. Normalizing both
 * programs covers both directions of a refactoring.
 *
 * <p>A rule claims a proof only if it rewrote at least one program. Programs that are equal without
 * rewriting belong to the earlier stages, which may have declined them for a reason of their own
 * (for example, the alpha-renaming stage's reserved identifier prefix).
 */
final class NormalFormCheck {

  /** One normalizing rule and the words its results use. */
  interface Rule {

    /**
     * Rewrites {@code unit} in place to the rule's normal form.
     *
     * @return the number of rewriting steps taken
     */
    int normalize(CtCompilationUnit unit, Deadline deadline) throws DeadlineExceededException;

    /** The detail when neither program was rewritten. */
    String nothingApplied();

    /** Prefix for a remaining difference, after the given numbers of steps. */
    String differenceContext(int stepsOriginal, int stepsRefactored);

    /** The detail of a proof, after the given numbers of steps. */
    String provedDetail(int stepsOriginal, int stepsRefactored);
  }

  private NormalFormCheck() {}

  static StageResult run(VerificationRequest request, Deadline deadline, Rule rule)
      throws DeadlineExceededException {
    SpoonParser.Parsed original;
    SpoonParser.Parsed refactored;
    try {
      original = SpoonParser.parse(request.originalSource());
    } catch (SpoonParser.ParseFailure e) {
      return StageResult.inconclusive(ReasonCode.PARSE_ERROR, "original: " + e.getMessage());
    }
    deadline.check();
    try {
      refactored = SpoonParser.parse(request.refactoredSource());
    } catch (SpoonParser.ParseFailure e) {
      return StageResult.inconclusive(ReasonCode.PARSE_ERROR, "refactored: " + e.getMessage());
    }
    deadline.check();
    if (original.wrapped() != refactored.wrapped()) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH, "one input is a full compilation unit, the other a bare member");
    }

    Optional<String> unsupported = ConstructGuard.firstUnsupported(original.unit());
    if (unsupported.isPresent()) {
      return StageResult.inconclusive(
          ReasonCode.UNSUPPORTED_CONSTRUCT, "original: " + unsupported.get());
    }
    unsupported = ConstructGuard.firstUnsupported(refactored.unit());
    if (unsupported.isPresent()) {
      return StageResult.inconclusive(
          ReasonCode.UNSUPPORTED_CONSTRUCT, "refactored: " + unsupported.get());
    }

    int stepsOriginal = rule.normalize(original.unit(), deadline);
    int stepsRefactored = rule.normalize(refactored.unit(), deadline);
    if (stepsOriginal + stepsRefactored == 0) {
      return StageResult.inconclusive(ReasonCode.NO_MATCH, rule.nothingApplied());
    }

    Optional<String> difference =
        StructuralComparator.firstDifference(original.unit(), refactored.unit());
    if (difference.isPresent()) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH,
          rule.differenceContext(stepsOriginal, stepsRefactored) + ": " + difference.get());
    }
    if (!AlphaRenamingCheck.spoonEqualsAgrees(original.unit(), refactored.unit())) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH, "Spoon's structural equality disagrees with the comparator");
    }
    return StageResult.proved(rule.provedDetail(stepsOriginal, stepsRefactored));
  }
}
