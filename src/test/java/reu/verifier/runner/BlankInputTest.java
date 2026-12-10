package reu.verifier.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import reu.verifier.testsupport.Stages;

/** A blank file is rejected before any stage runs, even when both files are equally blank. */
class BlankInputTest {

  private static final Deadline LONG = Deadline.after(Duration.ofSeconds(30));

  @ParameterizedTest(name = "[{index}] {2}")
  @CsvSource(
      delimiter = '|',
      value = {
        "''|''|both empty",
        "'  \n\t\r\n'|'  \n\t\r\n'|both whitespace only",
        "''|'class A {}'|original empty",
        "'class A {}'|' \n'|refactored whitespace only",
      })
  void blankInputIsAnInputErrorAndNoStageRuns(String original, String refactored, String why) {
    Stages.Counting stage = Stages.proving("anything", 0);
    VerificationReport report =
        new StageRunner(List.of(stage))
            .run(VerificationRequest.ofSources(original, refactored), LONG);

    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.provedBy()).isEmpty();
    assertThat(report.attempts()).hasSize(1);
    Attempt attempt = report.attempts().get(0);
    assertThat(attempt.stageId()).isEqualTo(StageRunner.RUNNER_ID);
    assertThat(((StageResult.Inconclusive) attempt.result()).reason())
        .isEqualTo(ReasonCode.INPUT_ERROR);
    assertThat(stage.calls()).isZero();
  }

  @ParameterizedTest(name = "[{index}] {0}")
  @CsvSource(
      delimiter = '|',
      value = {"''|both sources", "' '|both sources"})
  void productionStagesNeverProveBlankFiles(String blank, String expectedDetail) {
    VerificationReport report =
        StageRunner.discover().run(VerificationRequest.ofSources(blank, blank), LONG);
    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts().get(0).result().detail()).startsWith(expectedDetail);
  }
}
