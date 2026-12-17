package reu.verifier.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.api.Deadline;
import reu.verifier.api.VerificationRequest;
import reu.verifier.stage0.ExactTextStage;
import reu.verifier.stage1.AlphaRenamingStage;
import reu.verifier.stage1.CombinedStage;
import reu.verifier.stage1.ConsolidateConditionalStage;
import reu.verifier.stage1.ConsolidateFragmentsStage;
import reu.verifier.stage1.InlineTempStage;
import reu.verifier.stage1.SlideStatementsStage;
import reu.verifier.testsupport.FakeStage2;
import reu.verifier.testsupport.ServiceRegistration;

/**
 * A new stage plugs in by registration alone. The fake Stage 2 is added through a {@code
 * META-INF/services} file, exactly as a real Stage 2 would be, and the unchanged {@link
 * StageRunner} picks it up, orders it after Stages 0 and 1, and consults it only when they are
 * inconclusive. The end-to-end counterpart is {@code reu.verifier.e2e.PluggableStageIT}.
 */
class PluggableStageTest {

  private static final Deadline DEADLINE = Deadline.after(Duration.ofSeconds(60));

  /** A pair Stages 0 and 1 cannot prove: the method bodies really differ. */
  private static final VerificationRequest BEYOND_STAGE_1 =
      VerificationRequest.ofSources(
          "class A { int f(int x) { return x + x; } }",
          "class A { int f(int x) { return 2 * x; } }");

  @Test
  void fakeStage2IsDiscoveredAndOrderedAfterStage1(@TempDir Path dir) throws Exception {
    try (URLClassLoader loader =
        ServiceRegistration.loaderWithExtraStages(dir, List.of(FakeStage2.class))) {
      assertThat(StageRunner.discover(loader).stageIds())
          .containsExactly(
              ExactTextStage.ID,
              AlphaRenamingStage.ID,
              InlineTempStage.ID,
              SlideStatementsStage.ID,
              ConsolidateConditionalStage.ID,
              ConsolidateFragmentsStage.ID,
              CombinedStage.ID,
              FakeStage2.ID);
    }
  }

  @Test
  void fakeStage2ProvesWhatStages0And1CannotWithoutRunnerChanges(@TempDir Path dir)
      throws Exception {
    try (URLClassLoader loader =
        ServiceRegistration.loaderWithExtraStages(dir, List.of(FakeStage2.class))) {
      VerificationReport report = StageRunner.discover(loader).run(BEYOND_STAGE_1, DEADLINE);

      assertThat(report.verdict()).isEqualTo(Verdict.EQUIVALENT);
      assertThat(report.provedBy()).contains(FakeStage2.ID);
      assertThat(report.attempts())
          .extracting(Attempt::stageId, Attempt::outcome)
          .containsExactly(
              org.assertj.core.groups.Tuple.tuple(ExactTextStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(AlphaRenamingStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(InlineTempStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(SlideStatementsStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(ConsolidateConditionalStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(ConsolidateFragmentsStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(CombinedStage.ID, "NO_MATCH"),
              org.assertj.core.groups.Tuple.tuple(FakeStage2.ID, "PROVED"));
    }
  }

  @Test
  void earlierStagesStillWinWhenTheyProve(@TempDir Path dir) throws Exception {
    VerificationRequest identical =
        VerificationRequest.ofSources(
            "class A { int f() { return 1; } }", "class A { int f() { return 1; } }");
    try (URLClassLoader loader =
        ServiceRegistration.loaderWithExtraStages(dir, List.of(FakeStage2.class))) {
      VerificationReport report = StageRunner.discover(loader).run(identical, DEADLINE);

      assertThat(report.provedBy()).contains(ExactTextStage.ID);
      assertThat(report.attempts()).extracting(Attempt::stageId).containsExactly(ExactTextStage.ID);
    }
  }

  @Test
  void withoutRegistrationThePairStaysInconclusive() {
    VerificationReport report = StageRunner.discover().run(BEYOND_STAGE_1, DEADLINE);
    assertThat(report.verdict()).isEqualTo(Verdict.INCONCLUSIVE);
  }
}
