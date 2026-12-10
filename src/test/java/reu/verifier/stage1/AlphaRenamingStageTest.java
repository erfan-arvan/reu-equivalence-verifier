package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

class AlphaRenamingStageTest {

  private final AlphaRenamingStage stage = new AlphaRenamingStage();

  private StageResult check(String original, String refactored) throws Exception {
    return stage.attempt(
        VerificationRequest.ofSources(original, refactored),
        Deadline.after(Duration.ofSeconds(60)));
  }

  private static ReasonCode reason(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    return ((StageResult.Inconclusive) result).reason();
  }

  @Nested
  class Proves {

    @Test
    void renamedParametersAndLocals() throws Exception {
      assertThat(
              check(
                  "class A { int f(int a) { int b = a + 1; return b * 2; } }",
                  "class A { int f(int input) { int next = input + 1; return next * 2; } }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void formattingAndCommentsOnly() throws Exception {
      assertThat(
              check(
                  "class A { int f(int a) { return a; } }",
                  "/** doc */\nclass A {\n  // note\n  int f(int a)\n  {\n    return /* same */ a;\n  }\n}\n"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void consistentSwapOfTwoNames() throws Exception {
      assertThat(
              check(
                  "class A { int f(int a, int b) { return a - b; } }",
                  "class A { int f(int b, int a) { return b - a; } }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void literalSpellingOnly() throws Exception {
      assertThat(
              check("class A { int f() { return 0x10; } }", "class A { int f() { return 16; } }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void constructorsAndStaticMethods() throws Exception {
      assertThat(
              check(
                  "class A { int v; A(int x) { v = x; } static int g(int y) { return y; } }",
                  "class A { int v; A(int value) { v = value; } static int g(int input) { return input; } }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void unknownProjectTypes() throws Exception {
      assertThat(
              check(
                  "import x.Bar; class A extends Base { int f(Bar b) { int n = b.size(); return helper(n) + inherited; } }",
                  "import x.Bar; class A extends Base { int f(Bar bar) { int size = bar.size(); return helper(size) + inherited; } }"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void bareMethods() throws Exception {
      assertThat(check("int f(int a) { return a; }", "int f(int x) { return x; }"))
          .isInstanceOf(StageResult.Proved.class);
    }
  }

  @Nested
  @Tag("soundness")
  class NeverProvesDifferentPrograms {

    @Test
    void swappedUses() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f(int a, int b) { return a - b; } }",
                      "class A { int f(int a, int b) { return b - a; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void renameCapturingAField() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int t = 5; int f(int a) { int s = a; return s + t; } }",
                      "class A { int t = 5; int f(int a) { int t = a; return t + t; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void mergedVariables() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f() { int a = 1; int b = 2; a = a + b; return a * b; } }",
                      "class A { int f() { int a = 1; int b = 2; a = a + b; return a * a; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void switchCaseKind() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f(int k) { int r = 0; switch (k) { case 1: r += 1; default: r += 2; } return r; } }",
                      "class A { int f(int k) { int r = 0; switch (k) { case 1 -> r += 1; default -> r += 2; } return r; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void literalType() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { long f(int x) { return x * 1000000; } }",
                      "class A { long f(int x) { return x * 1000000L; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void renamedMethodOrField() throws Exception {
      assertThat(
              reason(
                  check("class A { int f() { return 1; } }", "class A { int g() { return 1; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
      assertThat(reason(check("class A { int x; }", "class A { int y; }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void changedImport() throws Exception {
      assertThat(
              reason(
                  check(
                      "import java.util.List; class A { List f() { return null; } }",
                      "import java.awt.List; class A { List f() { return null; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void addedModifier() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f(int a) { return a; } }",
                      "class A { synchronized int f(int a) { return a; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void codeHiddenInCommentByUnicodeEscape() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f(int x) { return x; } }",
                      "class A { int f(int x) { // \\u000a x = x + 1;\n return x; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void typoLeavingAnUnresolvedName() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f() { int count = 1; return count; } }",
                      "class A { int f() { int total = 1; return count; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }
  }

  @Nested
  class StopsOutsideItsScope {

    @Test
    void syntaxError() throws Exception {
      StageResult result =
          check(
              "class A { int f(int a) { return a; } }", "class A { int f(int a) { return a +; } }");
      assertThat(reason(result)).isEqualTo(ReasonCode.PARSE_ERROR);
      assertThat(result.detail()).startsWith("refactored:");
    }

    @Test
    void compileErrorThatIsNotAMissingDependency() throws Exception {
      assertThat(
              reason(
                  check(
                      "class A { int f() { int a = 1; return a; } }",
                      "class A { int f() { int a = \"x\"; return a; } }")))
          .isEqualTo(ReasonCode.PARSE_ERROR);
    }

    @Test
    void lambda() throws Exception {
      StageResult result =
          check(
              "class A { Runnable f() { return () -> {}; } }",
              "class A { Runnable f() { return () -> {}; } }");
      assertThat(reason(result)).isEqualTo(ReasonCode.UNSUPPORTED_CONSTRUCT);
      assertThat(result.detail()).contains("lambda");
    }

    @Test
    void everyGeneratedNameUsesTheReservedPrefix() {
      // Freshness of canonical names relies on this; see AlphaRenamer.
      assertThat(AlphaRenamer.PREFIX).startsWith(AlphaRenamingStage.RESERVED_PREFIX);
      assertThat(SpoonParser.WRAPPER_CLASS).startsWith(AlphaRenamingStage.RESERVED_PREFIX);
    }

    @Test
    void reservedPrefix() throws Exception {
      assertThat(reason(check("class A { int __reu_v0; }", "class A { int __reu_v0; }")))
          .isEqualTo(ReasonCode.UNSUPPORTED_CONSTRUCT);
    }

    @Test
    void snippetComparedWithClass() throws Exception {
      assertThat(reason(check("int f() { return 1; }", "class A { int f() { return 1; } }")))
          .isEqualTo(ReasonCode.NO_MATCH);
    }

    @Test
    void expiredDeadline() {
      org.assertj.core.api.Assertions.assertThatThrownBy(
              () ->
                  stage.attempt(
                      VerificationRequest.ofSources("class A {}", "class A {}"),
                      Deadline.after(Duration.ZERO)))
          .isInstanceOf(reu.verifier.api.DeadlineExceededException.class);
    }
  }
}
