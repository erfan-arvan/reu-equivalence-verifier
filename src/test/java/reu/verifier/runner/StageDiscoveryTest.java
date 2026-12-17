package reu.verifier.runner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import reu.verifier.stage0.ExactTextStage;
import reu.verifier.stage1.AlphaRenamingStage;
import reu.verifier.stage1.CombinedStage;
import reu.verifier.stage1.ConsolidateConditionalStage;
import reu.verifier.stage1.ConsolidateFragmentsStage;
import reu.verifier.stage1.InlineTempStage;
import reu.verifier.stage1.SlideStatementsStage;

class StageDiscoveryTest {

  @Test
  void productionRegistersExactlyStage0ThenStage1() {
    assertThat(StageRunner.discover().stageIds())
        .containsExactly(
            ExactTextStage.ID,
            AlphaRenamingStage.ID,
            InlineTempStage.ID,
            SlideStatementsStage.ID,
            ConsolidateConditionalStage.ID,
            ConsolidateFragmentsStage.ID,
            CombinedStage.ID);
  }
}
