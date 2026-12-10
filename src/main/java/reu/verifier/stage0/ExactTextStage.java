package reu.verifier.stage0;

import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 0: the refactored source text is exactly the original source text.
 *
 * <p>The only normalization is of line terminators ({@code \r\n} and {@code \r} become {@code \n}).
 * This is sound because the Java Language Specification (JLS 3.4) treats the three terminators
 * identically: they end {@code //} comments the same way, cannot occur inside string or character
 * literals, and are normalized to {@code \n} inside text blocks (JLS 3.10.6). Nothing else is
 * normalized; formatting and comment changes are left to later stages.
 */
public final class ExactTextStage implements Stage {

  public static final String ID = "stage0/exact-text";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 0;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline) {
    String original = normalizeLineTerminators(request.originalSource());
    String refactored = normalizeLineTerminators(request.refactoredSource());
    if (original.equals(refactored)) {
      return StageResult.proved("source texts are identical up to line terminators");
    }
    return StageResult.inconclusive(ReasonCode.NO_MATCH, firstDifference(original, refactored));
  }

  static String normalizeLineTerminators(String source) {
    return source.replace("\r\n", "\n").replace('\r', '\n');
  }

  private static String firstDifference(String a, String b) {
    int line = 1;
    int limit = Math.min(a.length(), b.length());
    for (int i = 0; i < limit; i++) {
      if (a.charAt(i) != b.charAt(i)) {
        return "texts differ at line " + line;
      }
      if (a.charAt(i) == '\n') {
        line++;
      }
    }
    return "texts differ at line " + line + " (one text is a prefix of the other)";
  }
}
