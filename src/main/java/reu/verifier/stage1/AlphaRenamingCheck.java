package reu.verifier.stage1;

import java.util.List;
import java.util.Optional;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtType;
import spoon.support.visitor.equals.EqualsVisitor;

/**
 * The work of {@link AlphaRenamingStage}: the two programs are equal up to formatting, comments,
 * and consistent renaming of parameters and local variables (alpha-renaming).
 *
 * <p>The check normalizes each program on its own and compares the results: if N(P) and N(Q) are
 * structurally equal, then P is equivalent to N(P) = N(Q), which is equivalent to Q. Soundness thus
 * reduces to N preserving behavior on a single program (see {@link AlphaRenamer}) and to the
 * comparison not equating different models (see {@link StructuralComparator}). Later rules can be
 * added as further normalizers without changing this argument.
 */
final class AlphaRenamingCheck {

  private AlphaRenamingCheck() {}

  static StageResult run(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    if (request.originalSource().contains(AlphaRenamingStage.RESERVED_PREFIX)
        || request.refactoredSource().contains(AlphaRenamingStage.RESERVED_PREFIX)) {
      return StageResult.inconclusive(
          ReasonCode.UNSUPPORTED_CONSTRUCT,
          "source contains the reserved identifier prefix " + AlphaRenamingStage.RESERVED_PREFIX);
    }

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

    int renamedOriginal;
    int renamedRefactored;
    try {
      renamedOriginal = AlphaRenamer.canonicalize(original.unit());
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return StageResult.inconclusive(ReasonCode.UNRESOLVED_BINDING, "original: " + e.getMessage());
    }
    try {
      renamedRefactored = AlphaRenamer.canonicalize(refactored.unit());
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return StageResult.inconclusive(
          ReasonCode.UNRESOLVED_BINDING, "refactored: " + e.getMessage());
    }
    deadline.check();

    Optional<String> difference =
        StructuralComparator.firstDifference(original.unit(), refactored.unit());
    if (difference.isPresent()) {
      return StageResult.inconclusive(ReasonCode.NO_MATCH, difference.get());
    }
    // Second, independent opinion: Spoon's own structural equality must agree.
    if (!spoonEqualsAgrees(original.unit(), refactored.unit())) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH, "Spoon's structural equality disagrees with the comparator");
    }
    if (renamedOriginal != renamedRefactored) {
      return StageResult.inconclusive(
          ReasonCode.INTERNAL_ERROR, "equal models with different numbers of variables");
    }
    return StageResult.proved(
        "equal up to formatting, comments and consistent renaming of "
            + renamedOriginal
            + " parameter/local variable declaration(s)");
  }

  /** Spoon's own structural equality, used as a second opinion on {@link StructuralComparator}. */
  static boolean spoonEqualsAgrees(CtCompilationUnit left, CtCompilationUnit right) {
    List<CtType<?>> leftTypes = left.getDeclaredTypes();
    List<CtType<?>> rightTypes = right.getDeclaredTypes();
    if (leftTypes.size() != rightTypes.size()) {
      return false;
    }
    for (int i = 0; i < leftTypes.size(); i++) {
      if (!EqualsVisitor.equals(leftTypes.get(i), rightTypes.get(i))) {
        return false;
      }
    }
    return true;
  }
}
