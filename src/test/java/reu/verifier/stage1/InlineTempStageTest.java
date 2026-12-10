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
 * The Inline Temp stage on small pairs. Each declined pair differs from a proved one in exactly the
 * condition it tests. The corpus ({@code src/test/resources/corpus/* /inline-temp-*}) runs the same
 * kinds of pairs with witnesses that execute both versions.
 */
class InlineTempStageTest {

  private final InlineTempStage stage = new InlineTempStage();

  /** Members shared by the pairs: a counting call, helpers with exact int signatures. */
  private static final String MEMBERS =
      "int calls; int k0; int[] arr = new int[4];"
          + " int next() { calls++; return calls; }"
          + " int scale(int v) { return v * 3; }"
          + " int two(int a, int b) { return a * 10 + b; }";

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
    assertThat(stage.id()).isEqualTo("stage1/inline-temp");
    assertThat(stage.order()).isEqualTo(15);
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiter = '|',
        value = {
          "int f(int a) { int t = a + 1; return t * 2; }"
              + "|int f(int a) { return (a + 1) * 2; }|use first in a binary operator",
          "int f(int k) { int t = next(); return k + t; }"
              + "|int f(int k) { return k + next(); }|effectful e after a parameter read",
          "int f(int k) { int t = next(); return -k * t; }"
              + "|int f(int k) { return -k * next(); }|after a negated parameter",
          "int f() { int t = next(); return 5 - t; }"
              + "|int f() { return 5 - next(); }|after a literal",
          "int f(int x) { int t = scale(x); return two(1, t); }"
              + "|int f(int x) { return two(1, scale(x)); }|second argument after a literal",
          "int f() { int t = next(); return scale(t); }"
              + "|int f() { return scale(next()); }|first argument of an implicit-this call",
          "int f() { int t = next(); if (t > 2) { return 1; } return 0; }"
              + "|int f() { if (next() > 2) { return 1; } return 0; }|if condition",
          "int f(int a) { int t = a * a; int u = t; return u; }"
              + "|int f(int a) { int u = a * a; return u; }|into a local initializer",
          "int f(int a) { int t = next(); k0 = t; return k0; }"
              + "|int f(int a) { k0 = next(); return k0; }|right-hand side of a field assignment",
          "int f(int[] b, int a) { int t = next(); b[a] = t; return b[a]; }"
              + "|int f(int[] b, int a) { b[a] = next(); return b[a]; }|array store, local array",
          "int f() { int t = next(); return Integer.valueOf(t); }"
              + "|int f() { return Integer.valueOf(next()); }|argument of a static call",
          "int f(int a) { int t = next(); a += t; return a; }"
              + "|int f(int a) { a += next(); return a; }|compound assignment to a parameter",
          "int f(int a) { int t = a / 0; return t; }"
              + "|int f(int a) { return a / 0; }|initializer that always throws",
          "int f(int a) { int t = k0; return t; }"
              + "|int f(int a) { return k0; }|field read of the own class",
          "int f(int a) { final int t = 4; return a * t; }"
              + "|int f(int a) { return a * 4; }|final constant",
          "int f(int a, int b) { int x = a * 2; int y = x + b; int z = y - 1; return z; }"
              + "|int f(int a, int b) { return a * 2 + b - 1; }|chain of three",
        })
    void inlinesInTheOriginal(String original, String refactored, String why) throws Exception {
      assertThat(check(original, refactored)).as(why).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void extractVariableIsTheSameRuleInTheOtherProgram() throws Exception {
      String withTemp = "int f(int k) { int t = next(); return k + t; }";
      String inlined = "int f(int k) { return k + next(); }";
      assertThat(check(withTemp, inlined)).isInstanceOf(StageResult.Proved.class);
      assertThat(check(inlined, withTemp)).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void temporariesInBothProgramsAreInlined() throws Exception {
      assertThat(
              check(
                  "int f(int a) { int t = a + 1; int u = t * 2; return u; }",
                  "int f(int a) { int u = (a + 1) * 2; return u; }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void reportsHowManyTemporariesWereInlined() throws Exception {
      StageResult result =
          check(
              "int f(int a) { int t = a + 1; return t; }",
              "int f(int a) { int t = a + 1; int u = t; return u; }");
      assertThat(result.detail()).contains("1 temporary(ies) in the original and 2");
    }
  }

  @Nested
  @Tag("soundness")
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f() { int t = next(); return t + t; }"
              + " ## int f() { return next() + next(); } ## two uses",
          "int f() { int t = next(); return next() + t; }"
              + " ## int f() { return next() + next(); } ## call evaluated before the use",
          "int f() { int t = next(); return k0 + t; }"
              + " ## int f() { return k0 + next(); } ## field read evaluated before the use",
          "int f(int a) { int t = a = a + 1; return a + t; }"
              + " ## int f(int a) { return a + (a = a + 1); } ## e assigns a local read before the use",
          "int f(int a) { int t = a++; return a + t; }"
              + " ## int f(int a) { return a + a++; } ## e increments a local read before the use",
          "int f(int a) { int t = next(); return two(next(), t); }"
              + " ## int f(int a) { return two(next(), next()); } ## earlier argument is a call",
          "boolean f(boolean c) { int t = next(); return c && t > 0; }"
              + " ## boolean f(boolean c) { return c && next() > 0; } ## right operand of &&",
          "boolean f(boolean c) { int t = next(); return c || t > 0; }"
              + " ## boolean f(boolean c) { return c || next() > 0; } ## right operand of ||",
          "int f(boolean c) { int t = next(); return c ? t : 0; }"
              + " ## int f(boolean c) { return c ? next() : 0; } ## branch of ?:",
          "int f() { int t = k0; k0 = 1; return t; }"
              + " ## int f() { k0 = 1; return k0; } ## statement between definition and use",
          "int f() { int i = 0; int t = next(); while (i < t) { i++; } return i; }"
              + " ## int f() { int i = 0; while (i < next()) { i++; } return i; } ## loop condition",
          "int f() { int t = next(); for (int i = 0; i < 1; i++) { k0 = t; } return k0; }"
              + " ## int f() { for (int i = 0; i < 1; i++) { k0 = next(); } return k0; } ## loop body",
          "int f(boolean c) { int t = next(); if (c) { return t; } return 0; }"
              + " ## int f(boolean c) { if (c) { return next(); } return 0; } ## if branch",
          "int f() { int t = next(); k0 += t; return k0; }"
              + " ## int f() { k0 += next(); return k0; } ## compound assignment to a field",
          "int f() { int t = next(); arr[k0] = t; return 0; }"
              + " ## int f() { arr[k0] = next(); return 0; } ## array index read from a field",
          "int f() { int t = next(); return new int[t].length; }"
              + " ## int f() { return new int[next()].length; } ## array creation",
          "int f() { int t = arr[0]; return t; }"
              + " ## int f() { return arr[0]; } ## array read: type not in the certain grammar",
          "int f() { int t = next(); return (int) (long) t; }"
              + " ## int f() { return (int) (long) next(); } ## cast on the use",
          "long f() { long t = next(); return t; }"
              + " ## long f() { return next(); } ## temporary is not int",
          "int f() { var t = next(); return t; }"
              + " ## int f() { return next(); } ## temporary declared with var",
          "int f() { int t = unknown(); return t; }"
              + " ## int f() { return unknown(); } ## initializer type not certain",
          "int f() { int t = Integer.parseInt(\"1\"); return t; }"
              + " ## int f() { return Integer.parseInt(\"1\"); } ## initializer is a JDK call",
          "boolean f() { int t = 1; return (\"a\" + t) == \"a1\"; }"
              + " ## boolean f() { return (\"a\" + 1) == \"a1\"; } ## constant into a non-final temporary",
          "int f() { @Deprecated int t = next(); return t; }"
              + " ## int f() { return next(); } ## annotated temporary",
          "int f() { int t = next(); x: return t; }"
              + " ## int f() { x: return next(); } ## labelled use",
        })
    void doesNotInline(String original, String refactored, String why) throws Exception {
      assertDeclined(check(original, refactored));
    }

    @Test
    void nameDeclaredAtTheUseIsNotCaptured() throws Exception {
      // Inlined, k0 in the initializer would bind to the new local (which does not compile).
      assertThat(
              check(
                  "int f() { int t = k0 + 1; int k0 = t; return k0; }",
                  "int f() { int k0 = k0 + 1; return k0; }"))
          .isInstanceOf(StageResult.Inconclusive.class);
    }

    @Test
    void overloadWithAWiderParameterIsNotTrusted() throws Exception {
      // own(long) applied to an int argument: another overload in an unseen supertype could win.
      assertDeclined(
          checkSources(
              "class A extends Base { int own(long v) { return 1; }"
                  + " int f() { int t = own(2); return t; } }",
              "class A extends Base { int own(long v) { return 1; }"
                  + " int f() { return own(2); } }"));
    }

    @Test
    void nothingToInlineIsNotAProof() throws Exception {
      StageResult result =
          check("int f(int a) { return a; }", "int f(int a) { /* same */ return a; }");
      assertDeclined(result);
      assertThat(result.detail()).isEqualTo("no temporary could be inlined");
    }

    @Test
    void differentProgramsAfterInliningAreNotProved() throws Exception {
      assertDeclined(
          check("int f(int a) { int t = a + 1; return t; }", "int f(int a) { return a + 2; }"));
    }
  }

  @Test
  void unsupportedConstructsStopTheStage() throws Exception {
    StageResult result =
        check(
            "int f() { int t = next(); Runnable r = () -> {}; return t; }",
            "int f() { Runnable r = () -> {}; return next(); }");
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason())
        .isEqualTo(ReasonCode.UNSUPPORTED_CONSTRUCT);
  }

  @Test
  void parseErrorsStopTheStage() throws Exception {
    StageResult result = checkSources("class A { int f( }", "class A { int f() { return 1; } }");
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.PARSE_ERROR);
  }
}
