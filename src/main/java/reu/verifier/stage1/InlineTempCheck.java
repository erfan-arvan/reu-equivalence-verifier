package reu.verifier.stage1;

import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.declaration.CtCompilationUnit;

/**
 * The work of {@link InlineTempStage}: {@link NormalFormCheck} with the {@link InlineTemp}
 * normalizer, which inlines every eligible temporary. Normalizing both programs covers both
 * directions, Inline Temp and Extract Variable.
 */
final class InlineTempCheck {

  private static final NormalFormCheck.Rule RULE =
      new NormalFormCheck.Rule() {
        @Override
        public int normalize(CtCompilationUnit unit, Deadline deadline)
            throws DeadlineExceededException {
          return InlineTemp.inlineAll(unit, deadline);
        }

        @Override
        public String nothingApplied() {
          return "no temporary could be inlined";
        }

        @Override
        public String differenceContext(int stepsOriginal, int stepsRefactored) {
          return "after inlining " + stepsOriginal + " + " + stepsRefactored + " temporaries";
        }

        @Override
        public String provedDetail(int stepsOriginal, int stepsRefactored) {
          return "equal after inlining "
              + stepsOriginal
              + " temporary(ies) in the original and "
              + stepsRefactored
              + " in the refactored program";
        }
      };

  private InlineTempCheck() {}

  static StageResult run(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return NormalFormCheck.run(request, deadline, RULE);
  }
}
