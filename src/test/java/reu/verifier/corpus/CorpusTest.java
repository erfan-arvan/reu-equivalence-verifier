package reu.verifier.corpus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.api.Deadline;
import reu.verifier.runner.Attempt;
import reu.verifier.runner.StageRunner;
import reu.verifier.runner.Verdict;
import reu.verifier.runner.VerificationReport;
import reu.verifier.testsupport.CorpusCase;
import reu.verifier.testsupport.WitnessRunner;

/**
 * Runs the production pipeline on every labeled pair in {@code src/test/resources/corpus}.
 *
 * <p>To add a case, add a directory; no test code changes. Non-equivalent cases are the soundness
 * suite: a failure there means the verifier proved a false equivalence and blocks merging.
 */
class CorpusTest {

  private static final StageRunner RUNNER = StageRunner.discover();

  private static VerificationReport verify(CorpusCase c) throws IOException {
    return RUNNER.run(c.request(), Deadline.after(Duration.ofSeconds(60)));
  }

  private static Map<String, String> outcomes(VerificationReport report) {
    return report.attempts().stream().collect(Collectors.toMap(Attempt::stageId, Attempt::outcome));
  }

  private static void assertStageExpectations(CorpusCase c, VerificationReport report) {
    assertThat(outcomes(report))
        .as("stage outcomes")
        .containsAllEntriesOf(c.expectedStageOutcomes());
  }

  @TestFactory
  Stream<DynamicTest> equivalentCasesAreProvedByTheExpectedStage() throws IOException {
    return CorpusCase.load(CorpusCase.EQUIVALENT).stream()
        .map(
            c ->
                dynamicTest(
                    c.name(),
                    () -> {
                      VerificationReport report = verify(c);
                      assertThat(report.verdict())
                          .as(c.description() + " " + report)
                          .isEqualTo(Verdict.EQUIVALENT);
                      assertThat(report.provedBy()).isEqualTo(c.expectedProvedBy());
                      assertStageExpectations(c, report);
                    }));
  }

  @Tag("soundness")
  @TestFactory
  Stream<DynamicTest> nonEquivalentCasesAreNeverProved() throws IOException {
    return CorpusCase.load(CorpusCase.NON_EQUIVALENT).stream()
        .map(
            c ->
                dynamicTest(
                    c.name(),
                    () -> {
                      VerificationReport report = verify(c);
                      assertThat(report.verdict())
                          .as("FALSE EQUIVALENCE: " + c.description() + " " + report)
                          .isEqualTo(Verdict.INCONCLUSIVE);
                      assertStageExpectations(c, report);
                    }));
  }

  @TestFactory
  Stream<DynamicTest> outOfScopeCasesStopWithTheExpectedReason() throws IOException {
    return CorpusCase.load(CorpusCase.OUT_OF_SCOPE).stream()
        .map(
            c ->
                dynamicTest(
                    c.name(),
                    () -> {
                      VerificationReport report = verify(c);
                      assertThat(report.verdict())
                          .as(c.description())
                          .isEqualTo(Verdict.INCONCLUSIVE);
                      assertStageExpectations(c, report);
                    }));
  }

  /** The "non-equivalent" labels are themselves checked: running the witness shows a difference. */
  @Tag("soundness")
  @TestFactory
  Stream<DynamicTest> nonEquivalentLabelsAreConfirmedByWitnesses(@TempDir Path work)
      throws IOException {
    return CorpusCase.load(CorpusCase.NON_EQUIVALENT).stream()
        .map(
            c ->
                dynamicTest(
                    c.name(),
                    () -> {
                      Path witness =
                          c.witness().orElseThrow(() -> new AssertionError("missing Witness.java"));
                      var before =
                          WitnessRunner.observe(
                              c.original(), witness, work.resolve(c.name() + "/original"));
                      var after =
                          WitnessRunner.observe(
                              c.refactored(), witness, work.resolve(c.name() + "/refactored"));
                      assertThat(after)
                          .as("witness must expose a behavior difference")
                          .isNotEqualTo(before);
                    }));
  }

  /** A sanity check on equivalent labels: where a witness exists, both versions agree on it. */
  @TestFactory
  Stream<DynamicTest> equivalentWitnessesAgree(@TempDir Path work) throws IOException {
    return CorpusCase.load(CorpusCase.EQUIVALENT).stream()
        .filter(c -> c.witness().isPresent())
        .map(
            c ->
                dynamicTest(
                    c.name(),
                    () -> {
                      Path witness = c.witness().orElseThrow();
                      var before =
                          WitnessRunner.observe(
                              c.original(), witness, work.resolve(c.name() + "/original"));
                      var after =
                          WitnessRunner.observe(
                              c.refactored(), witness, work.resolve(c.name() + "/refactored"));
                      assertThat(after).isEqualTo(before);
                    }));
  }

  @TestFactory
  Stream<DynamicTest> corpusIsWellFormed() throws IOException {
    List<CorpusCase> all = CorpusCase.all();
    return Stream.of(
        dynamicTest(
            "has cases in every category",
            () ->
                assertThat(all.stream().map(CorpusCase::label).distinct())
                    .containsExactlyInAnyOrder(
                        CorpusCase.EQUIVALENT, CorpusCase.NON_EQUIVALENT, CorpusCase.OUT_OF_SCOPE)),
        dynamicTest(
            "labels agree with expected verdicts",
            () ->
                assertThat(all)
                    .allSatisfy(
                        c -> {
                          boolean equivalent = c.label().equals(CorpusCase.EQUIVALENT);
                          assertThat(c.expectedVerdict())
                              .as(c.toString())
                              .isEqualTo(equivalent ? Verdict.EQUIVALENT : Verdict.INCONCLUSIVE);
                          assertThat(c.expectedProvedBy().isPresent())
                              .as(c.toString())
                              .isEqualTo(equivalent);
                          assertThat(c.description()).as(c.toString()).isNotBlank();
                        })),
        dynamicTest(
            "every non-equivalent case has a witness",
            () ->
                assertThat(CorpusCase.load(CorpusCase.NON_EQUIVALENT))
                    .allSatisfy(c -> assertThat(c.witness()).as(c.toString()).isPresent())),
        dynamicTest(
            "every out-of-scope case names the stage-1 outcome",
            () ->
                assertThat(CorpusCase.load(CorpusCase.OUT_OF_SCOPE))
                    .allSatisfy(
                        c ->
                            assertThat(c.expectedStageOutcomes())
                                .as(c.toString())
                                .containsKey("stage1/alpha-renaming"))));
  }
}
