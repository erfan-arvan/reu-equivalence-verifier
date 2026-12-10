package reu.verifier.stage0;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Line terminators are normalized only when no text contains <code>&#92;u</code>: an escaped
 * carriage return combines with the raw terminator after it. The behavior difference itself is
 * shown by the corpus case {@code non-equivalent/unicode-cr-escape-before-line-terminator}, whose
 * witness runs both programs.
 */
class UnicodeEscapeLineTerminatorTest {

  private static final String ESCAPED_CR = "\\u000d";

  private final ExactTextStage stage = new ExactTextStage();

  private StageResult check(String original, String refactored) {
    return stage.attempt(
        VerificationRequest.ofSources(original, refactored), Deadline.after(Duration.ofSeconds(5)));
  }

  private static String textBlock(String afterEscape) {
    return "class S {\n  String s() {\n    return \"\"\"\n      a"
        + ESCAPED_CR
        + afterEscape
        + "b\"\"\";\n  }\n}\n";
  }

  private static void assertNoMatch(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.NO_MATCH);
  }

  @Tag("soundness")
  @Test
  void escapedCrFollowedByRawCrIsNotEscapedCrFollowedByRawLf() {
    assertNoMatch(check(textBlock("\r"), textBlock("\n")));
    assertNoMatch(check(textBlock("\n"), textBlock("\r")));
  }

  @Tag("soundness")
  @Test
  void escapedCrFollowedByRawCrLfIsNotEscapedCrFollowedByRawLf() {
    assertNoMatch(check(textBlock("\r\n"), textBlock("\n")));
  }

  @Test
  void identicalTextsWithEscapesAreStillProved() {
    assertThat(check(textBlock("\r"), textBlock("\r"))).isInstanceOf(StageResult.Proved.class);
  }

  @Test
  void anyBackslashUDisablesNormalization() {
    String original = "class A {\r\n  // see C:\\users\r\n}\r\n";
    String refactored = "class A {\n  // see C:\\users\n}\n";
    StageResult result = check(original, refactored);
    assertNoMatch(result);
    assertThat(result.detail()).contains("line terminators not normalized");
  }

  @Test
  void textsWithoutBackslashUAreStillNormalized() {
    assertThat(
            check("class A {\r\n  String s = \"\\n\";\r\n}", "class A {\n  String s = \"\\n\";\n}"))
        .isInstanceOf(StageResult.Proved.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"\\u000d", "\\uuu000D", "\\\\u0041", "x\\uy"})
  void detectsEveryBackslashU(String text) {
    assertThat(ExactTextStage.mayContainUnicodeEscape(text)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "u000d", "\\n\\t", "/u000d", "\\ u000d"})
  void ignoresTextsWithoutBackslashU(String text) {
    assertThat(ExactTextStage.mayContainUnicodeEscape(text)).isFalse();
  }
}
