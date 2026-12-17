package reu.verifier.stage1;

import java.util.Optional;
import java.util.stream.Collectors;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/** The work of {@link CombinedStage}: input checks, then {@link CombinedSearch}. */
final class CombinedCheck {

  private CombinedCheck() {}

  static StageResult run(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return run(request, deadline, CombinedSearch.Config.fromSystemProperties());
  }

  static StageResult run(
      VerificationRequest request, Deadline deadline, CombinedSearch.Config config)
      throws DeadlineExceededException {
    String originalSource = request.originalSource();
    String refactoredSource = request.refactoredSource();
    // The search compares programs up to alpha-renaming, whose new names use this prefix.
    if (originalSource.contains(AlphaRenamingStage.RESERVED_PREFIX)
        || refactoredSource.contains(AlphaRenamingStage.RESERVED_PREFIX)) {
      return StageResult.inconclusive(
          ReasonCode.UNSUPPORTED_CONSTRUCT,
          "source contains the reserved identifier prefix " + AlphaRenamingStage.RESERVED_PREFIX);
    }
    SpoonParser.Parsed original;
    SpoonParser.Parsed refactored;
    try {
      original = SpoonParser.parse(originalSource);
    } catch (SpoonParser.ParseFailure e) {
      return StageResult.inconclusive(ReasonCode.PARSE_ERROR, "original: " + e.getMessage());
    }
    deadline.check();
    try {
      refactored = SpoonParser.parse(refactoredSource);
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
    try {
      AlphaRenamer.canonicalize(original.unit());
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return StageResult.inconclusive(ReasonCode.UNRESOLVED_BINDING, "original: " + e.getMessage());
    }
    try {
      AlphaRenamer.canonicalize(refactored.unit());
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return StageResult.inconclusive(
          ReasonCode.UNRESOLVED_BINDING, "refactored: " + e.getMessage());
    }

    CombinedSearch.Outcome outcome =
        CombinedSearch.run(originalSource, refactoredSource, config, deadline);
    if (outcome instanceof CombinedSearch.Met met) {
      Certificate certificate = met.certificate();
      return StageResult.proved(
          "equal after "
              + certificate.size()
              + " step(s); original: "
              + describe(certificate.original())
              + "; refactored: "
              + describe(certificate.refactored())
              + "; "
              + met.statesExpanded()
              + " state(s) expanded; certificate replayed and checked");
    }
    CombinedSearch.NotMet notMet = (CombinedSearch.NotMet) outcome;
    return StageResult.inconclusive(
        ReasonCode.NO_MATCH,
        "no common program found ("
            + notMet.reason()
            + "; "
            + notMet.statesExpanded()
            + " state(s) expanded)");
  }

  private static String describe(java.util.List<Certificate.Choice> choices) {
    return choices.isEmpty()
        ? "[]"
        : choices.stream()
            .map(Certificate.Choice::toString)
            .collect(Collectors.joining(", ", "[", "]"));
  }
}
