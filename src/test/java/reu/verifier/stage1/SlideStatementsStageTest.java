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
 * The Slide Statements stage on small pairs. Each declined pair differs from a proved one in the
 * condition it tests. The corpus ({@code src/test/resources/corpus/* /slide-statements-*}) runs the
 * same kinds of pairs with witnesses that execute both versions.
 */
class SlideStatementsStageTest {

  private final SlideStatementsStage stage = new SlideStatementsStage();

  /** Members shared by the pairs: a counting call, fields and an array. */
  private static final String MEMBERS =
      "int calls; int k0; int[] arr = new int[4];"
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
    assertThat(stage.id()).isEqualTo("stage1/slide-statements");
    assertThat(stage.order()).isEqualTo(16);
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(int a, int b) { int x = a + 1; int y = b * 2; return x - y; }"
              + " ## int f(int a, int b) { int y = b * 2; int x = a + 1; return x - y; }"
              + " ## two independent declarations",
          "int f(int a) { int x; int y; x = a; y = a + 1; return x * y; }"
              + " ## int f(int a) { int x; int y; y = a + 1; x = a; return x * y; }"
              + " ## two assignments that only share a read",
          "int f(int a, int b) { a++; b -= 3; return a * b; }"
              + " ## int f(int a, int b) { b -= 3; a++; return a * b; }"
              + " ## increment and compound assignment of different locals",
          "int f(int a, int b) { int x = a; int y = b; int z = a + b; return x + y + z; }"
              + " ## int f(int a, int b) { int z = a + b; int x = a; int y = b; return x + y + z; }"
              + " ## three statements permuted",
          "int f(int a) { int t = a * 2; log(); return t; }"
              + " ## int f(int a) { log(); int t = a * 2; return t; }"
              + " ## declaration slides past a call",
          "int f(int a) { int t = a + 1; k0 = 5; return t + k0; }"
              + " ## int f(int a) { k0 = 5; int t = a + 1; return t + k0; }"
              + " ## declaration slides past a field write",
          "int f(int a) { int t = a + 1; arr[a] = 3; return t; }"
              + " ## int f(int a) { arr[a] = 3; int t = a + 1; return t; }"
              + " ## declaration slides past a statement that may throw",
          "int f(int a) { int t = a + 1; if (a > 0) { k0 = a; } return t; }"
              + " ## int f(int a) { if (a > 0) { k0 = a; } int t = a + 1; return t; }"
              + " ## declaration slides past an if that reads the same local",
          "int f(int a, int b) { int t = a + 1; int u = b + 2; next(); return t * u; }"
              + " ## int f(int a, int b) { next(); int u = b + 2; int t = a + 1; return t * u; }"
              + " ## two declarations slide past a call and each other",
          "int f(boolean c, int a, int b) { if (c) { int x = a; int y = b; return x - y; } return 0; }"
              + " ## int f(boolean c, int a, int b) { if (c) { int y = b; int x = a; return x - y; }"
              + " return 0; } ## inside a nested block",
          "long f(long a, boolean c) { long x = a << 2; boolean d = !c && a > 0; return d ? x : -x; }"
              + " ## long f(long a, boolean c) { boolean d = !c && a > 0; long x = a << 2;"
              + " return d ? x : -x; } ## long and boolean operators",
          "int f(int a) { int t = a; l: k0 = 1; return t + k0; }"
              + " ## int f(int a) { l: k0 = 1; int t = a; return t + k0; }"
              + " ## declaration slides past a labelled statement",
        })
    void reordersEitherProgram(String original, String refactored, String why) throws Exception {
      assertThat(check(original, refactored)).as(why).isInstanceOf(StageResult.Proved.class);
      assertThat(check(refactored, original)).as(why).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void reportsHowManyBlocksWereReordered() throws Exception {
      StageResult result =
          check(
              "int f(int a, int b) { int x = a; int y = b; return x - y; }",
              "int f(int a, int b) { int y = b; int x = a; return x - y; }");
      assertThat(result.detail()).contains("block(s) of the original and");
    }
  }

  @Nested
  @Tag("soundness")
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(int a) { int x = a; a = 2; return x; }"
              + " ## int f(int a) { a = 2; int x = a; return x; } ## write after read of a local",
          "int f(int a) { a = 1; a = 2; return a; }"
              + " ## int f(int a) { a = 2; a = 1; return a; } ## two writes of a local",
          "int f(int a) { int x = a++; int y = a; return x + y; }"
              + " ## int f(int a) { int y = a; int x = a++; return x + y; } ## increment in an initializer",
          "int f() { next(); log(); return calls; }"
              + " ## int f() { log(); next(); return calls; } ## two calls",
          "int f() { k0 = 1; calls = 2; return k0 + calls; }"
              + " ## int f() { calls = 2; k0 = 1; return k0 + calls; } ## two field writes",
          "int f(int a) { int x; x = a + 1; next(); return x; }"
              + " ## int f(int a) { int x; next(); x = a + 1; return x; }"
              + " ## assignment (not a declaration) past a call",
          "int f() { int t = next(); k0 = 1; return t + k0; }"
              + " ## int f() { k0 = 1; int t = next(); return t + k0; } ## initializer calls",
          "int f(int a, int b) { int t = a / b; k0 = 1; return t; }"
              + " ## int f(int a, int b) { k0 = 1; int t = a / b; return t; } ## division may throw",
          "int f(int a, int b) { int t = a % b; k0 = 1; return t; }"
              + " ## int f(int a, int b) { k0 = 1; int t = a % b; return t; } ## remainder may throw",
          "int f(Integer b) { int t = b; k0 = 1; return t; }"
              + " ## int f(Integer b) { k0 = 1; int t = b; return t; } ## unboxing may throw",
          "int f(int a) { int t = a; a = next(); return t + a; }"
              + " ## int f(int a) { a = next(); int t = a; return t + a; }"
              + " ## other statement writes what the initializer reads",
          "int f(int a) { int t = (int) (long) a; k0 = 1; return t; }"
              + " ## int f(int a) { k0 = 1; int t = (int) (long) a; return t; } ## cast",
          "int f(int a) { int t = k0; k0 = a; return t; }"
              + " ## int f(int a) { k0 = a; int t = k0; return t; } ## initializer reads a field",
          "int f(int a) { var t = a; k0 = 1; return t; }"
              + " ## int f(int a) { k0 = 1; var t = a; return t; } ## declaration with var",
        })
    void doesNotReorder(String original, String refactored, String why) throws Exception {
      assertDeclined(check(original, refactored));
      assertDeclined(check(refactored, original));
    }

    @Test
    void nothingMovesPastAJumpOrAConstructorCall() throws Exception {
      // The moved versions do not compile; the stage must not prove them in either direction.
      String[][] pairs = {
        {
          "int f(int a) { int t = a + 1; return k0; }", "int f(int a) { return k0; int t = a + 1; }"
        },
        {
          "class B extends A { B(int a) { super(); int t = a; k0 = t; } }",
          "class B extends A { B(int a) { int t = a; super(); k0 = t; } }"
        },
      };
      for (String[] pair : pairs) {
        String original =
            pair[0].startsWith("class") ? pair[0] : "class A { " + MEMBERS + " " + pair[0] + " }";
        String refactored =
            pair[1].startsWith("class") ? pair[1] : "class A { " + MEMBERS + " " + pair[1] + " }";
        assertThat(checkSources(original, refactored)).isInstanceOf(StageResult.Inconclusive.class);
        assertThat(checkSources(refactored, original)).isInstanceOf(StageResult.Inconclusive.class);
      }
    }

    @Test
    void declarationDoesNotCaptureAFieldOfTheSameName() throws Exception {
      // Moved first, the local k0 would capture the write meant for the field: f returns 3, not a.
      assertDeclined(
          check(
              "int f(int a) { k0 = 3; int k0 = a; return k0; }",
              "int f(int a) { int k0 = a; k0 = 3; return k0; }"));
    }

    @Test
    void nothingToReorderIsNotAProof() throws Exception {
      StageResult result =
          check("int f(int a) { return a; }", "int f(int a) { /* same */ return a; }");
      assertDeclined(result);
      assertThat(result.detail()).isEqualTo("no statements could be reordered");
    }

    @Test
    void differentProgramsAfterReorderingAreNotProved() throws Exception {
      assertDeclined(
          check(
              "int f(int a, int b) { int x = a; int y = b; return x - y; }",
              "int f(int a, int b) { int y = b; int x = a; return y - x; }"));
    }
  }

  @Test
  void unsupportedConstructsStopTheStage() throws Exception {
    StageResult result =
        check(
            "int f(int a) { int t = a; Runnable r = () -> {}; return t; }",
            "int f(int a) { Runnable r = () -> {}; int t = a; return t; }");
    assertThat(((StageResult.Inconclusive) result).reason())
        .isEqualTo(ReasonCode.UNSUPPORTED_CONSTRUCT);
  }

  @Test
  void parseErrorsStopTheStage() throws Exception {
    StageResult result = checkSources("class A { int f( }", "class A { int f() { return 1; } }");
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.PARSE_ERROR);
  }
}
