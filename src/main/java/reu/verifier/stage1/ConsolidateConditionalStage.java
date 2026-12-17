package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, fourth rule: the two programs are equal once conditions that guard the same statement
 * are merged with {@code &&} or {@code ||} (Consolidate Conditional Expression, in either program).
 *
 * <p>This class mentions no Spoon type, so discovering stages does not load Spoon (see {@link
 * ConsolidateConditional}).
 */
public final class ConsolidateConditionalStage implements Stage {

  public static final String ID = "stage1/consolidate-conditional";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 17;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return ConsolidateConditional.check(request, deadline);
  }
}
