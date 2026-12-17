package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Stage 1, third rule: the two programs are equal once the statements of every block are put into a
 * canonical order, moving statements only past statements they are independent of (Slide
 * Statements, in either program).
 *
 * <p>This class mentions no Spoon type, so discovering stages does not load Spoon (see {@link
 * SlideStatements}).
 */
public final class SlideStatementsStage implements Stage {

  public static final String ID = "stage1/slide-statements";

  @Override
  public String id() {
    return ID;
  }

  @Override
  public int order() {
    return 16;
  }

  @Override
  public StageResult attempt(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return SlideStatements.check(request, deadline);
  }
}
