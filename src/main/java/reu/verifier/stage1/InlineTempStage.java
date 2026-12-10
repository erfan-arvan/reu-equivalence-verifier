package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, second rule: the two programs are equal once single-use {@code int} temporaries are
 * inlined (Inline Temp), in either program. A temporary inlined in the refactored program proves
 * Inline Temp; one inlined in the original proves its inverse, Extract Variable.
 *
 * <p>This class mentions no Spoon type, so discovering stages does not load Spoon (see {@link
 * InlineTempCheck}).
 */
public final class InlineTempStage implements Stage {

  public static final String ID = "stage1/inline-temp";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 15;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return InlineTempCheck.run(request, deadline);
  }
}
