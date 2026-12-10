package reu.verifier.runner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.testsupport.Stages;
import reu.verifier.testsupport.StubbornStage;

class StageRunnerTest {

  private static final Deadline LONG = Deadline.after(Duration.ofSeconds(30));

  @Test
  void runsStagesInOrderAndStopsAtFirstProof() {
    var late = Stages.proving("late", 30);
    var first = Stages.noMatch("first", 0);
    var second = Stages.proving("second", 10);

    VerificationReport report =
        new StageRunner(List.of(late, first, second)).run(Stages.ANY_REQUEST, LONG);

    assertThat(report.verdict()).isEqualTo(Verdict.EQUIVALENT);
    assertThat(report.provedBy()).contains("second");
    assertThat(report.attempts()).extracting(Attempt::stageId).containsExactly("first", "second");
    assertThat(late.calls()).isZero();
  }

  @Test
  void allInconclusiveGivesInconclusive() {
    VerificationReport report =
        new StageRunner(List.of(Stages.noMatch("a", 0), Stages.noMatch("b", 1)))
            .run(Stages.ANY_REQUEST, LONG);

    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.provedBy()).isEmpty();
    assertThat(report.attempts())
        .extracting(Attempt::outcome)
        .containsExactly("NO_MATCH", "NO_MATCH");
  }

  @Test
  void noStagesGivesInconclusive() {
    VerificationReport report = new StageRunner(List.of()).run(Stages.ANY_REQUEST, LONG);
    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts()).isEmpty();
  }

  @Test
  void exceptionInStageIsInconclusiveAndLaterStagesStillRun() {
    var next = Stages.proving("next", 1);
    VerificationReport report =
        new StageRunner(List.of(Stages.throwing("boom", 0, new IllegalStateException("bad")), next))
            .run(Stages.ANY_REQUEST, LONG);

    Attempt failed = report.attempts().get(0);
    assertThat(failed.outcome()).isEqualTo("INTERNAL_ERROR");
    assertThat(failed.result().detail()).contains("IllegalStateException").contains("bad");
    assertThat(report.provedBy()).contains("next");
  }

  @Test
  void errorsSuchAsStackOverflowAreContained() {
    var overflowing =
        Stages.of(
            "deep",
            0,
            (r, d) -> {
              throw new StackOverflowError();
            });
    VerificationReport report = new StageRunner(List.of(overflowing)).run(Stages.ANY_REQUEST, LONG);
    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts().get(0).outcome()).isEqualTo("INTERNAL_ERROR");
  }

  @Test
  void nullResultIsInconclusive() {
    VerificationReport report =
        new StageRunner(List.of(Stages.of("null", 0, (r, d) -> null)))
            .run(Stages.ANY_REQUEST, LONG);
    assertThat(report.attempts().get(0).outcome()).isEqualTo("INTERNAL_ERROR");
  }

  @Test
  void stageThrowingDeadlineExceededIsTimeout() {
    var stage =
        Stages.of(
            "checks",
            0,
            (r, d) -> {
              throw new DeadlineExceededException();
            });
    VerificationReport report = new StageRunner(List.of(stage)).run(Stages.ANY_REQUEST, LONG);
    assertThat(report.attempts().get(0).outcome()).isEqualTo("TIMEOUT");
  }

  @Test
  @Timeout(10)
  void slowStageTimesOutAndRemainingStagesAreSkipped() {
    var slow = Stages.sleepingThenProving("slow", 0, 60_000);
    var after = Stages.proving("after", 1);

    VerificationReport report =
        new StageRunner(List.of(slow, after))
            .run(Stages.ANY_REQUEST, Deadline.after(Duration.ofMillis(200)));

    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts())
        .extracting(Attempt::outcome)
        .containsExactly("TIMEOUT", "SKIPPED");
    assertThat(after.calls()).isZero();
  }

  @Test
  @Timeout(10)
  void stageThatIgnoresInterruptionCannotHoldTheRunPastTheDeadline() {
    long start = System.nanoTime();
    VerificationReport report =
        new StageRunner(List.of(new StubbornStage()))
            .run(Stages.ANY_REQUEST, Deadline.after(Duration.ofMillis(300)));

    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts().get(0).outcome()).isEqualTo("TIMEOUT");
  }

  @Test
  void expiredDeadlineSkipsEveryStage() {
    var stage = Stages.proving("never", 0);
    VerificationReport report =
        new StageRunner(List.of(stage)).run(Stages.ANY_REQUEST, Deadline.after(Duration.ZERO));
    assertThat(report.attempts()).extracting(Attempt::outcome).containsExactly("SKIPPED");
    assertThat(stage.calls()).isZero();
  }

  @Test
  void longDetailsAreTruncated() {
    String longText = "x".repeat(10_000);
    VerificationReport report =
        new StageRunner(
                List.of(
                    Stages.of(
                        "verbose",
                        0,
                        (r, d) -> StageResult.inconclusive(ReasonCode.NO_MATCH, longText))))
            .run(Stages.ANY_REQUEST, LONG);
    assertThat(report.attempts().get(0).result().detail())
        .hasSizeLessThanOrEqualTo(300)
        .endsWith("...");
  }

  @Test
  void rejectsDuplicateIdsAndOrders() {
    assertThatThrownBy(
            () -> new StageRunner(List.of(Stages.noMatch("a", 0), Stages.noMatch("a", 1))))
        .hasMessageContaining("duplicate stage id");
    assertThatThrownBy(
            () -> new StageRunner(List.of(Stages.noMatch("a", 0), Stages.noMatch("b", 0))))
        .hasMessageContaining("duplicate stage order");
  }

  @Test
  void reportRejectsInconsistentVerdicts() {
    Attempt noMatch =
        new Attempt("a", StageResult.inconclusive(ReasonCode.NO_MATCH, "x"), Duration.ZERO);
    assertThatThrownBy(
            () ->
                new VerificationReport(
                    Verdict.EQUIVALENT, java.util.Optional.of("a"), List.of(noMatch)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
