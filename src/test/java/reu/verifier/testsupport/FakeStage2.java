package reu.verifier.testsupport;

import reu.verifier.api.Deadline;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * A stand-in for a future Stage 2 (e.g. bounded model checking). It accepts every pair, so it must
 * never be registered outside tests. It exists to show that a new stage plugs in through {@link
 * java.util.ServiceLoader} alone, with no change to the runner, the CLI or the Python adapter.
 */
public final class FakeStage2 implements Stage {

  public static final String ID = "stage2/fake";
  public static final String DETAIL = "fake stage 2 accepts every pair (test only)";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 20;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline) {
    return StageResult.proved(DETAIL);
  }
}
