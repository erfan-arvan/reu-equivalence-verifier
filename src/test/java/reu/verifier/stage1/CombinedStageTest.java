package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
 * The combined stage: pairs that need steps of several rules, the ablation switches, the limits,
 * and the certificate. The corpus ({@code src/test/resources/corpus/* /combined-*}) runs mixed
 * pairs with witnesses that execute both versions.
 */
class CombinedStageTest {

  /** Members shared by the pairs: counting calls and fields. */
  private static final String MEMBERS =
      "int calls; int k0; int next() { calls++; return calls; } void log() { calls += 10; }";

  private static final CombinedSearch.Config DEFAULTS = CombinedSearch.Config.defaults();

  private static String wrap(String body) {
    return "class A { " + MEMBERS + " " + body + " }";
  }

  private static StageResult check(String original, String refactored, CombinedSearch.Config config)
      throws Exception {
    return CombinedCheck.run(
        VerificationRequest.ofSources(wrap(original), wrap(refactored)),
        Deadline.after(Duration.ofSeconds(60)),
        config);
  }

  private static StageResult check(String original, String refactored) throws Exception {
    return check(original, refactored, DEFAULTS);
  }

  private static CombinedSearch.Config with(
      boolean normalize, boolean search, boolean guided, boolean twoSided) {
    return new CombinedSearch.Config(
        normalize,
        search,
        guided,
        twoSided,
        DEFAULTS.maxDepth(),
        DEFAULTS.maxStates(),
        DEFAULTS.maxNormalizingSteps());
  }

  private static void assertDeclined(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.NO_MATCH);
  }

  /** Inline Temp, then a swap is needed first: normalization alone does not find it. */
  private static final String SLIDE_THEN_INLINE =
      "int f(int a) { int t = a * 2; log(); return t + 1; }";

  private static final String SLIDE_THEN_INLINE_DONE = "int f(int a) { log(); return a * 2 + 1; }";

  @Test
  void identityAndOrder() {
    CombinedStage stage = new CombinedStage();
    assertThat(stage.id()).isEqualTo("stage1/combined");
    assertThat(stage.order()).isEqualTo(19);
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(int a) { int t = a + 1; return t * 2; }"
              + " ## int f(int value) { return (value + 1) * 2; } ## inline temp and rename",
          SLIDE_THEN_INLINE + " ## " + SLIDE_THEN_INLINE_DONE + " ## slide, then inline",
          "boolean f(int a, int b) { int s = a + b; if (s > 0) { if (b > 0) { return true; } }"
              + " return false; } ## boolean f(int a, int b) { if (a + b > 0 && b > 0)"
              + " { return true; } return false; } ## inline, then merge nested ifs",
          "int f(int a) { if (a < 0) { return 0; } if (a > 9) { return 0; }"
              + " if (a == 5) { log(); k0 = 1; } else { log(); k0 = 2; } return k0; }"
              + " ## int f(int x) { if (x < 0 || x > 9) { return 0; } log();"
              + " if (x == 5) { k0 = 1; } else { k0 = 2; } return k0; }"
              + " ## merge guards, move a common prefix, rename",
          "int f(int a) { return (a + 1) * 2; }"
              + " ## int f(int a) { int t = a + 1; return t * 2; } ## extract variable",
        })
    void mixedRefactoringsInEitherDirection(String original, String refactored, String why)
        throws Exception {
      assertThat(check(original, refactored)).as(why).isInstanceOf(StageResult.Proved.class);
      assertThat(check(refactored, original)).as(why).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void reportsTheCertificate() throws Exception {
      StageResult result = check(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE);
      assertThat(result.detail())
          .contains("slide-statements: swap statements")
          .contains("inline-temp: inline t")
          .contains("certificate replayed and checked");
    }
  }

  @Nested
  @Tag("soundness")
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(int a) { int t = next(); return t + t; }"
              + " ## int f(int b) { return next() + next(); } ## two uses, renamed",
          "int f(int a) { k0 = 3; int k0 = a; return k0 + this.k0; }"
              + " ## int f(int a) { int k0 = a; k0 = 3; return k0 + this.k0; }"
              + " ## a declaration would capture a field",
          "int f() { if (next() > 1) { return 1; } if (next() > 2) { return 1; } return 0; }"
              + " ## int f() { if (next() > 2 || next() > 1) { return 1; } return 0; }"
              + " ## conditions swapped",
          "int f(int a) { int t = a * 2; log(); return t + 1; }"
              + " ## int f(int a) { log(); return a * 2 + 2; } ## different after slide and inline",
        })
    void doesNotProve(String original, String refactored, String why) throws Exception {
      assertDeclined(check(original, refactored));
      assertDeclined(check(refactored, original));
    }

    @Test
    void nothingToDoIsNotAProof() throws Exception {
      assertDeclined(check("int f(int a) { return a; }", "int f(int b) { return b; }"));
    }
  }

  @Nested
  class Configurations {

    @Test
    void normalizationAloneProvesWhatNeedsNoSearch() throws Exception {
      assertThat(
              check(
                  "int f(int a) { int t = a + 1; return t * 2; }",
                  "int f(int value) { return (value + 1) * 2; }",
                  with(true, false, true, true)))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void normalizationAloneMissesWhatNeedsSearch() throws Exception {
      StageResult result =
          check(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE, with(true, false, true, true));
      assertDeclined(result);
      assertThat(result.detail()).contains("search disabled");
    }

    @Test
    void unguidedSearchAlsoFindsIt() throws Exception {
      assertThat(check(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE, with(false, true, false, true)))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void oneSidedSearchCannotUndoARefactoringOnlyTheOtherSideHas() throws Exception {
      // Only the refactored program has the temporary; one-sided search rewrites the original only.
      String inlined = "int f(int a) { return (a + 1) * 2; }";
      String extracted = "int f(int a) { int t = a + 1; return t * 2; }";
      assertDeclined(check(inlined, extracted, with(true, true, true, false)));
      assertThat(check(extracted, inlined, with(true, true, true, false)))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void theStateLimitStopsTheSearch() throws Exception {
      CombinedSearch.Config tiny = new CombinedSearch.Config(false, true, true, true, 8, 0, 100);
      StageResult result = check(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE, tiny);
      assertDeclined(result);
      assertThat(result.detail()).contains("state limit of 0 reached");
    }

    @Test
    void theDepthLimitStopsTheSearch() throws Exception {
      CombinedSearch.Config shallow =
          new CombinedSearch.Config(false, true, true, true, 1, 200, 100);
      StageResult result = check(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE, shallow);
      assertDeclined(result);
      assertThat(result.detail()).contains("within 1 step(s)");
    }
  }

  @Nested
  class Certificates {

    private Certificate find(String original, String refactored) throws Exception {
      CombinedSearch.Outcome outcome =
          CombinedSearch.run(
              wrap(original), wrap(refactored), DEFAULTS, Deadline.after(Duration.ofSeconds(60)));
      assertThat(outcome).isInstanceOf(CombinedSearch.Met.class);
      return ((CombinedSearch.Met) outcome).certificate();
    }

    @Test
    void aFoundCertificateReplays() throws Exception {
      Certificate certificate = find(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE);
      assertThat(
              Certificate.check(wrap(SLIDE_THEN_INLINE), wrap(SLIDE_THEN_INLINE_DONE), certificate))
          .isNull();
    }

    @Test
    void theSearchIsDeterministic() throws Exception {
      assertThat(find(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE))
          .isEqualTo(find(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE));
    }

    @Test
    void aTamperedCertificateIsRejected() throws Exception {
      Certificate certificate = find(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE);
      List<Certificate.Choice> dropped = new ArrayList<>(certificate.original());
      dropped.remove(dropped.size() - 1);
      assertThat(
              Certificate.check(
                  wrap(SLIDE_THEN_INLINE),
                  wrap(SLIDE_THEN_INLINE_DONE),
                  new Certificate(dropped, certificate.refactored())))
          .isNotNull();

      Certificate.Choice first = certificate.original().get(0);
      List<Certificate.Choice> renumbered = new ArrayList<>(certificate.original());
      renumbered.set(
          0,
          new Certificate.Choice(
              first.ruleId(), first.kind(), first.index() + 5, first.description()));
      assertThat(
              Certificate.check(
                  wrap(SLIDE_THEN_INLINE),
                  wrap(SLIDE_THEN_INLINE_DONE),
                  new Certificate(renumbered, certificate.refactored())))
          .startsWith("replay failed");
    }

    @Test
    void aCertificateForADifferentPairIsRejected() throws Exception {
      Certificate certificate = find(SLIDE_THEN_INLINE, SLIDE_THEN_INLINE_DONE);
      assertThat(
              Certificate.check(
                  wrap(SLIDE_THEN_INLINE),
                  wrap("int f(int a) { log(); return a * 2 + 2; }"),
                  certificate))
          .isNotNull();
    }
  }

  @Test
  void unsupportedConstructsStopTheStage() throws Exception {
    StageResult result =
        check(
            "int f(int a) { int t = a; Runnable r = () -> {}; return t; }",
            "int f(int a) { Runnable r = () -> {}; return a; }");
    assertThat(((StageResult.Inconclusive) result).reason())
        .isEqualTo(ReasonCode.UNSUPPORTED_CONSTRUCT);
  }

  @Test
  void parseErrorsStopTheStage() throws Exception {
    StageResult result =
        CombinedCheck.run(
            VerificationRequest.ofSources(
                "class A { int f( }", "class A { int f() { return 1; } }"),
            Deadline.after(Duration.ofSeconds(60)),
            DEFAULTS);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.PARSE_ERROR);
  }
}
