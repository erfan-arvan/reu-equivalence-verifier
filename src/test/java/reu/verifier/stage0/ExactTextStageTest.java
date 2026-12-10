package reu.verifier.stage0;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

class ExactTextStageTest {

  private final ExactTextStage stage = new ExactTextStage();

  private StageResult check(String original, String refactored) {
    return stage.attempt(
        VerificationRequest.ofSources(original, refactored), Deadline.after(Duration.ofSeconds(5)));
  }

  @Test
  void identicalTextIsProved() {
    assertThat(check("class A { int f() { return 1; } }", "class A { int f() { return 1; } }"))
        .isInstanceOf(StageResult.Proved.class);
  }

  @Test
  void lineTerminatorStyleDoesNotMatter() {
    assertThat(check("class A {\r\n  int x;\r\n}\r\n", "class A {\n  int x;\n}\n"))
        .isInstanceOf(StageResult.Proved.class);
    assertThat(check("class A {\r  int x;\r}", "class A {\n  int x;\n}"))
        .isInstanceOf(StageResult.Proved.class);
  }

  @ParameterizedTest(name = "[{index}] {2}")
  @CsvSource(
      delimiter = '|',
      value = {
        "class A { int x; }|class A {  int x; }|extra space",
        "class A { int x; }|'class A { int x; } '|trailing space",
        "class A { int x; }|class A { int x; /* c */ }|added comment",
        "class A { int x; }|class A { int y; }|renamed field",
        "class A { int x; }|class A { int x;}|removed space",
      })
  void anyOtherDifferenceIsNoMatch(String original, String refactored, String why) {
    StageResult result = check(original, refactored);
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.NO_MATCH);
  }

  @Test
  void extraTrailingNewlineIsADifference() {
    assertThat(check("class A {}", "class A {}\n")).isInstanceOf(StageResult.Inconclusive.class);
  }

  @Test
  void reportsTheLineOfTheFirstDifference() {
    StageResult result = check("a\nb\nc\n", "a\nb\nX\n");
    assertThat(result.detail()).isEqualTo("texts differ at line 3");
  }

  @Test
  void normalizationTouchesOnlyLineTerminators() {
    assertThat(ExactTextStage.normalizeLineTerminators("a\r\nb\rc\n\td  "))
        .isEqualTo("a\nb\nc\n\td  ");
  }
}
