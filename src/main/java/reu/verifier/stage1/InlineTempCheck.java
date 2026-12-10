package reu.verifier.stage1;

import java.util.Optional;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * The work of {@link InlineTempStage}. Each program is normalized on its own by inlining every
 * eligible temporary ({@link InlineTemp}), and the results are compared structurally. If N(P) and
 * N(Q) are equal, then P is equivalent to N(P) = N(Q), which is equivalent to Q: soundness reduces
 * to each inlining step preserving behavior and to the comparison not equating different models.
 * Normalizing both programs covers both directions, Inline Temp and Extract Variable.
 *
 * <p>The stage claims a proof only if it inlined at least one temporary. Programs that are equal
 * without inlining belong to the earlier stages, which may have declined them for a reason of their
 * own (for example, the alpha-renaming stage's reserved identifier prefix).
 */
final class InlineTempCheck {

  private InlineTempCheck() {}

  static StageResult run(VerificationRequest request, Deadline deadline)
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

    int inlinedOriginal = InlineTemp.inlineAll(original.unit(), deadline);
    int inlinedRefactored = InlineTemp.inlineAll(refactored.unit(), deadline);
    if (inlinedOriginal + inlinedRefactored == 0) {
      return StageResult.inconclusive(ReasonCode.NO_MATCH, "no temporary could be inlined");
    }

    Optional<String> difference =
        StructuralComparator.firstDifference(original.unit(), refactored.unit());
    if (difference.isPresent()) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH,
          "after inlining "
              + inlinedOriginal
              + " + "
              + inlinedRefactored
              + " temporaries: "
              + difference.get());
    }
    if (!AlphaRenamingCheck.spoonEqualsAgrees(original.unit(), refactored.unit())) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH, "Spoon's structural equality disagrees with the comparator");
    }
    return StageResult.proved(
        "equal after inlining "
            + inlinedOriginal
            + " temporary(ies) in the original and "
            + inlinedRefactored
            + " in the refactored program");
  }
}
