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
 * The Consolidate Duplicate Conditional Fragments stage on small pairs. Each declined pair differs
 * from a proved one in the condition it tests. The corpus ({@code src/test/resources/corpus/*
 * /consolidate-fragments-*}) runs the same kinds of pairs with witnesses that execute both
 * versions.
 */
class ConsolidateFragmentsStageTest {

  private final ConsolidateFragmentsStage stage = new ConsolidateFragmentsStage();

  /** Members shared by the pairs: counting calls, fields and an array. */
  private static final String MEMBERS =
      "int calls; int k0; int k1; int t0; int[] arr = new int[4];"
          + " int next() { calls++; return calls; }"
          + " void log() { calls += 10; }";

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
    assertThat(stage.id()).isEqualTo("stage1/consolidate-fragments");
    assertThat(stage.order()).isEqualTo(18);
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "void f(boolean c) { if (c) { k0 = 1; next(); } else { k0 = 2; next(); } }"
              + " ## void f(boolean c) { if (c) { k0 = 1; } else { k0 = 2; } next(); }"
              + " ## postfix call",
          "int f(boolean c) { if (c) { k0 = 1; return k0 * 2; } else { k0 = 3; return k0 * 2; } }"
              + " ## int f(boolean c) { if (c) { k0 = 1; } else { k0 = 3; } return k0 * 2; }"
              + " ## postfix return",
          "void f(boolean c) { if (c) { k0 = 1; next(); log(); } else { k0 = 2; next(); log(); } }"
              + " ## void f(boolean c) { if (c) { k0 = 1; } else { k0 = 2; } next(); log(); }"
              + " ## two postfix statements",
          "int f(boolean c, int a) { if (c) { if (a > 0) { return a; } next(); }"
              + " else { k0 = a; next(); } return k0; }"
              + " ## int f(boolean c, int a) { if (c) { if (a > 0) { return a; } } else { k0 = a; }"
              + " next(); return k0; } ## postfix after a branch that may return",
          "void f(int a) { if (a > 0) { k0 = 1; next(); } else if (a < 0) { k0 = 2; next(); }"
              + " else { k0 = 3; next(); } }"
              + " ## void f(int a) { if (a > 0) { k0 = 1; } else if (a < 0) { k0 = 2; }"
              + " else { k0 = 3; } next(); } ## postfix out of an else-if chain",
          "void f(boolean c) { if (c) { k0 = 1; next(); } else { k0 = 2; next(); } }"
              + " ## void f(boolean c) { if (c) k0 = 1; else k0 = 2; next(); } ## branches without braces",
          "void f(int a) { if (a > 0) { next(); k0 = a; } else { next(); k0 = -a; } }"
              + " ## void f(int a) { next(); if (a > 0) { k0 = a; } else { k0 = -a; } }"
              + " ## prefix call before a local condition",
          "void f(int a) { if (a > 0) { arr[a] = 1; k0 = 1; } else { arr[a] = 1; k0 = 2; } }"
              + " ## void f(int a) { arr[a] = 1; if (a > 0) { k0 = 1; } else { k0 = 2; } }"
              + " ## prefix statement that may throw",
          "void f(int a, int b) { if (a < b) { next(); k0 = 1; log(); } else { next(); k0 = 2; log(); } }"
              + " ## void f(int a, int b) { next(); if (a < b) { k0 = 1; } else { k0 = 2; } log(); }"
              + " ## prefix and postfix together",
        })
    void movesFragmentsInEitherProgram(String original, String refactored, String why)
        throws Exception {
      assertThat(check(original, refactored)).as(why).isInstanceOf(StageResult.Proved.class);
      assertThat(check(refactored, original)).as(why).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void reportsHowManyFragmentsWereMoved() throws Exception {
      StageResult result =
          check(
              "void f(boolean c) { if (c) { k0 = 1; next(); } else { k0 = 2; next(); } }",
              "void f(boolean c) { if (c) { k0 = 1; } else { k0 = 2; } next(); }");
      assertThat(result.detail()).contains("1 duplicate fragment(s) out of conditionals");
    }
  }

  @Nested
  @Tag("soundness")
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "void f() { if (next() > 1) { log(); k0 = 1; } else { log(); k0 = 2; } }"
              + " ## void f() { log(); if (next() > 1) { k0 = 1; } else { k0 = 2; } }"
              + " ## prefix past a condition that calls",
          "void f(int a) { if (a > 0) { a = -a; k0 = a; } else { a = -a; k0 = a + 1; } }"
              + " ## void f(int a) { a = -a; if (a > 0) { k0 = a; } else { k0 = a + 1; } }"
              + " ## prefix writes what the condition reads",
          "void f() { if (k0 > 0) { k0 = 5; calls = 1; } else { k0 = 5; calls = 2; } }"
              + " ## void f() { k0 = 5; if (k0 > 0) { calls = 1; } else { calls = 2; } }"
              + " ## condition reads a field",
          "void f(int a, int b) { if (a / b > 0) { k0 = 1; calls = 1; } else { k0 = 1; calls = 2; } }"
              + " ## void f(int a, int b) { k0 = 1; if (a / b > 0) { calls = 1; } else { calls = 2; } }"
              + " ## condition may throw",
          "int f(boolean c) { if (c) { int t0 = 1; k0 = t0; } else { int t0 = 2; k0 = t0; }"
              + " return k0; } ## int f(boolean c) { if (c) { int t0 = 1; } else { int t0 = 2; }"
              + " k0 = t0; return k0; } ## postfix mentions a name declared in a branch",
          "int f(boolean c) { if (c) { k0 = 1; int k1 = 5; } else { k0 = 2; int k1 = 5; } return k1; }"
              + " ## int f(boolean c) { if (c) { k0 = 1; } else { k0 = 2; } int k1 = 5; return k1; }"
              + " ## postfix is a declaration",
          "void f(boolean c) { if (c) { k0 = 1; next(); } else { k0 = 2; log(); } }"
              + " ## void f(boolean c) { if (c) { k0 = 1; } else { k0 = 2; } next(); }"
              + " ## different fragments",
          "void f(boolean c) { if (c) { k0 = 1; next(); } }"
              + " ## void f(boolean c) { if (c) { k0 = 1; } next(); } ## no else",
          "void f(boolean c) { l: if (c) { if (k0 > 0) { break l; } next(); } else { next(); } }"
              + " ## void f(boolean c) { l: if (c) { if (k0 > 0) { break l; } } else { } next(); }"
              + " ## labelled if",
        })
    void doesNotMove(String original, String refactored, String why) throws Exception {
      assertDeclined(check(original, refactored));
      assertDeclined(check(refactored, original));
    }

    @Test
    void nothingToMoveIsNotAProof() throws Exception {
      StageResult result =
          check("int f(int a) { return a; }", "int f(int a) { /* same */ return a; }");
      assertDeclined(result);
      assertThat(result.detail())
          .isEqualTo("no duplicate fragment could be moved out of a conditional");
    }
  }

  @Test
  void parseErrorsStopTheStage() throws Exception {
    StageResult result = checkSources("class A { int f( }", "class A { int f() { return 1; } }");
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.PARSE_ERROR);
  }
}
