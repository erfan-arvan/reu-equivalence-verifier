package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, fifth rule: the two programs are equal once statements that both branches of an {@code
 * if} start or end with are moved out of it (Consolidate Duplicate Conditional Fragments, in either
 * program).
 *
 * <p>This class mentions no Spoon type, so discovering stages does not load Spoon (see {@link
 * ConsolidateFragments}).
 */
public final class ConsolidateFragmentsStage implements Stage {

  public static final String ID = "stage1/consolidate-fragments";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 18;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return ConsolidateFragments.check(request, deadline);
  }
}
