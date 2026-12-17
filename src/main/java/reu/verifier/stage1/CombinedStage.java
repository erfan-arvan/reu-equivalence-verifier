package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, combined: the two programs become equal (up to alpha-renaming) after any sequence of
 * steps of the registered rules, applied to either program and found by normalization and a bounded
 * search ({@link CombinedSearch}). The proof is a replayable certificate.
 *
 * <p>This class mentions no Spoon type, so discovering stages does not load Spoon (see {@link
 * CombinedCheck}).
 */
public final class CombinedStage implements Stage {

  public static final String ID = "stage1/combined";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 19;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return CombinedCheck.run(request, deadline);
  }
}
