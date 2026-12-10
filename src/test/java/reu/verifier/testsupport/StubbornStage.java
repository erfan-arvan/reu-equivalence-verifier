package reu.verifier.testsupport;

import reu.verifier.api.Deadline;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * A badly behaved plug-in: it ignores interruption and would run for ten minutes, then claim a
 * proof. Used to show that the runner's deadline holds even against such a stage.
 */
public final class StubbornStage implements Stage {

  public static final String ID = "stage9/stubborn";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 90;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline) {
    long end = System.nanoTime() + 600_000_000_000L;
    while (System.nanoTime() < end) {
      Thread.onSpinWait();
    }
    return StageResult.proved("should never be accepted");
  }
}
