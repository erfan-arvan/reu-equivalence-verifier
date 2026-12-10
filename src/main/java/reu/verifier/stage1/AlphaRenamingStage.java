package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, first rule: the two programs are equal up to formatting, comments, and consistent
 * renaming of parameters and local variables (alpha-renaming).
 *
 * <p>This class deliberately mentions no Spoon type, so that discovering and ordering stages does
 * not load Spoon; Spoon is loaded only when {@link #attempt} runs (see {@link AlphaRenamingCheck}).
 */
public final class AlphaRenamingStage implements Stage {

  public static final String ID = "stage1/alpha-renaming";

  /** Prefix of every identifier this stage introduces; inputs containing it are rejected. */
  static final String RESERVED_PREFIX = "__reu";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 10;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return AlphaRenamingCheck.run(request, deadline);
  }
}
