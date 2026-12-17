package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * The Consolidate Conditional Expression stage on small pairs. Each declined pair differs from a
 * proved one in the condition it tests. The corpus ({@code src/test/resources/corpus/*
 * /consolidate-conditional-*}) runs the same kinds of pairs with witnesses that execute both
 * versions.
 */
class ConsolidateConditionalStageTest {

  private final ConsolidateConditionalStage stage = new ConsolidateConditionalStage();

  /** Members shared by the pairs: a counting call and a field. */
  private static final String MEMBERS = "int calls; int k0; int next() { calls++; return calls; }";

  private StageResult check(String originalBody, String refactoredBody) throws Exception {
    return checkSources(
        "class A { " + MEMBERS + " " + originalBody + " }",
        "class A { " + MEMBERS + " " + refactoredBody + " }");
  }

  private StageResult checkSources(String original, String refactored) throws Exception {
    return stage.attempt(
        VerificationRequest.ofSources(original, refactored),
        Deadline.after(Duration.ofSeconds(60)));
  }

  private static void assertDeclined(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.NO_MATCH);
  }

  @Test
  void identityAndOrder() {
    assertThat(stage.id()).isEqualTo("stage1/consolidate-conditional");
    assertThat(stage.order()).isEqualTo(17);
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(boolean a, boolean b) { if (a) { if (b) { return 1; } } return 0; }"
              + " ## int f(boolean a, boolean b) { if (a && b) { return 1; } return 0; }"
              + " ## nested ifs into &&",
          "int f() { if (next() > 1) { if (next() > 2) { k0 = 1; } } return k0; }"
              + " ## int f() { if (next() > 1 && next() > 2) { k0 = 1; } return k0; }"
              + " ## nested ifs with effects and a body that completes normally",
          "void f(boolean a, boolean b, boolean c) { if (a) { if (b) { if (c) { k0 = 1; } } } }"
              + " ## void f(boolean a, boolean b, boolean c) { if (a && b && c) { k0 = 1; } }"
              + " ## three nested ifs",
          "int f(int a) { if (a < 0) { return -1; } if (a > 100) { return -1; } return a; }"
              + " ## int f(int a) { if (a < 0 || a > 100) { return -1; } return a; }"
              + " ## sequential guards that return",
          "void f(Object a, Object b) { if (a == null) throw new IllegalArgumentException(\"x\");"
              + " if (b == null) throw new IllegalArgumentException(\"x\"); k0 = 1; }"
              + " ## void f(Object a, Object b) { if (a == null || b == null)"
              + " throw new IllegalArgumentException(\"x\"); k0 = 1; } ## sequential guards that throw",
          "int f(int a) { if (a < 0) { return 0; } if (a == 7) { return 0; } if (a > 9) { return 0; }"
              + " return a; } ## int f(int a) { if (a < 0 || a == 7 || a > 9) { return 0; } return a; }"
              + " ## three sequential guards",
          "int f() { if (next() > 2) { return 0; } if (next() > 3) { return 0; } return calls; }"
              + " ## int f() { if (next() > 2 || next() > 3) { return 0; } return calls; }"
              + " ## sequential guards with effectful conditions",
          "int f(boolean a, boolean b) { if (a) { return 1; } else if (b) { return 1; } return 0; }"
              + " ## int f(boolean a, boolean b) { if (a || b) { return 1; } return 0; } ## else-if",
          "int f(boolean a, boolean b) { if (a) return 1; if (b) return 1; return 0; }"
              + " ## int f(boolean a, boolean b) { if (a || b) { return 1; } return 0; }"
              + " ## bodies without braces",
          "int f(boolean a, boolean b, boolean c) { if (a) { if (b) { return 1; } }"
              + " if (c) { return 1; } return 0; }"
              + " ## int f(boolean a, boolean b, boolean c) { if (a && b || c) { return 1; } return 0; }"
              + " ## nested then sequential",
          "int f(boolean a, boolean b) { if (a) { k0 = 1; return k0; } if (b) { k0 = 1; return k0; }"
              + " return 0; } ## int f(boolean a, boolean b) { if (a || b) { k0 = 1; return k0; }"
              + " return 0; } ## body block ending in return",
        })
    void mergesInEitherProgram(String original, String refactored, String why) throws Exception {
      assertThat(check(original, refactored)).as(why).isInstanceOf(StageResult.Proved.class);
      assertThat(check(refactored, original)).as(why).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void reportsHowManyConditionsWereMerged() throws Exception {
      StageResult result =
          check(
              "int f(boolean a, boolean b) { if (a) { if (b) { return 1; } } return 0; }",
              "int f(boolean a, boolean b) { if (a && b) { return 1; } return 0; }");
      assertThat(result.detail()).contains("1 condition(s) in the original and 0");
    }
  }

  @Nested
  @Tag("soundness")
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "void f(boolean a, boolean b) { if (a) { k0++; } if (b) { k0++; } }"
              + " ## void f(boolean a, boolean b) { if (a || b) { k0++; } }"
              + " ## sequential bodies that complete normally",
          "int f(boolean a, boolean b) { if (a) { return 1; } if (b) { return 2; } return 0; }"
              + " ## int f(boolean a, boolean b) { if (a || b) { return 1; } return 0; }"
              + " ## different bodies",
          "int f(boolean a, boolean b) { if (a) { if (b) { return 1; } } else { return 2; } return 0; }"
              + " ## int f(boolean a, boolean b) { if (a && b) { return 1; } else { return 2; } }"
              + " ## outer if has an else",
          "int f(boolean a, boolean b) { if (a) { k0 = 1; if (b) { return 1; } } return 0; }"
              + " ## int f(boolean a, boolean b) { if (a && b) { k0 = 1; return 1; } return 0; }"
              + " ## outer then-branch has another statement",
          "int f(boolean a) { if (a) { return 1; } if (next() > 0) { return 1; } return 0; }"
              + " ## int f(boolean a) { if (a | next() > 0) { return 1; } return 0; }"
              + " ## non-short-circuit |",
          "int f() { if (next() > 1) { return 1; } if (next() > 2) { return 1; } return 0; }"
              + " ## int f() { if (next() > 2 || next() > 1) { return 1; } return 0; }"
              + " ## conditions swapped",
          "int f(int[] xs, boolean a, boolean b) { for (int x : xs) { if (a) { break; }"
              + " if (b) { break; } k0 += x; } return k0; }"
              + " ## int f(int[] xs, boolean a, boolean b) { for (int x : xs) { if (a || b) { break; }"
              + " k0 += x; } return k0; } ## break is outside the model",
          "int f(boolean a, boolean b) { if (a) { return 1; } else if (b) { return 1; } else { k0 = 1; }"
              + " return 0; } ## int f(boolean a, boolean b) { if (a || b) { return 1; } return 0; }"
              + " ## else-if with a final else",
        })
    void doesNotMerge(String original, String refactored, String why) throws Exception {
      assertDeclined(check(original, refactored));
      assertDeclined(check(refactored, original));
    }

    @Test
    void labelledIfIsNotMerged() throws Exception {
      assertDeclined(
          check(
              "void f(boolean a, boolean b) { l: if (a) { if (b) { k0 = 1; } } }",
              "void f(boolean a, boolean b) { if (a && b) { k0 = 1; } }"));
    }

    @Test
    void nothingToMergeIsNotAProof() throws Exception {
      StageResult result =
          check("int f(int a) { return a; }", "int f(int a) { /* same */ return a; }");
      assertDeclined(result);
      assertThat(result.detail()).isEqualTo("no conditions could be merged");
    }
  }

  @Test
  void parseErrorsStopTheStage() throws Exception {
    StageResult result = checkSources("class A { int f( }", "class A { int f() { return 1; } }");
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.PARSE_ERROR);
  }
}
