package reu.verifier.stage0;

import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 0: the refactored source text is exactly the original source text.
 *
 * <p>Texts that are equal character for character are proved. Otherwise, the only normalization is
 * of line terminators ({@code \r\n} and {@code \r} become {@code \n}), and it is applied only when
 * neither text contains the characters <code>&#92;u</code>.
 *
 * <p>The restriction is needed because the compiler translates Unicode escapes before it splits
 * lines (JLS 3.3, 3.4). An escape that denotes a carriage return combines with the raw character
 * after it: followed by a raw {@code \r} it forms two line terminators, followed by a raw {@code
 * \n} only one. Inside a text block that changes the string's value, yet the two texts would be
 * equal after raw normalization. Without any <code>&#92;u</code> in the text there are no escapes,
 * every line terminator is raw, and JLS 3.4 treats the three terminators identically: they end
 * {@code //} comments the same way, cannot occur inside string or character literals, and are
 * normalized to {@code \n} inside text blocks (JLS 3.10.6). Checking for <code>&#92;u</code>
 * anywhere, rather than for real escapes of a carriage return, rejects more than necessary but
 * needs no lexer. Nothing else is normalized; formatting and comment changes are left to later
 * stages.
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
    String original = request.originalSource();
    String refactored = request.refactoredSource();
    if (original.equals(refactored)) {
      return StageResult.proved("source texts are identical");
    }
    if (mayContainUnicodeEscape(original) || mayContainUnicodeEscape(refactored)) {
      return StageResult.inconclusive(
          ReasonCode.NO_MATCH,
          firstDifference(original, refactored)
              + " (line terminators not normalized: a text contains \\u)");
    }
    String normalizedOriginal = normalizeLineTerminators(original);
    String normalizedRefactored = normalizeLineTerminators(refactored);
    if (normalizedOriginal.equals(normalizedRefactored)) {
      return StageResult.proved("source texts are identical up to line terminators");
    }
    return StageResult.inconclusive(
        ReasonCode.NO_MATCH, firstDifference(normalizedOriginal, normalizedRefactored));
  }

  /**
   * True if the text contains a backslash followed by {@code u}. Every Unicode escape contains this
   * pair (JLS 3.3); the converse need not hold, which only makes the check stricter.
   */
  static boolean mayContainUnicodeEscape(String source) {
    return source.contains("\\u");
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
