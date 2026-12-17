package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.code.CtBlock;
import spoon.reflect.code.CtIf;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtStatement;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The Consolidate Duplicate Conditional Fragments normalizer: a statement that both branches of an
 * {@code if} start or end with is moved out of the {@code if}. Two rewrites are applied until none
 * is left, each time to the first place in source order:
 *
 * <ol>
 *   <li><b>Postfix.</b> {@code if (e) { Q1; P } else { Q2; P }} becomes {@code if (e) { Q1 } else {
 *       Q2 } P}. This is the KeY/REFINITY model {@code ConsolidateDuplicateConditionalFragments/
 *       ExtractPostfix} (closed automatically), which has no side condition. If {@code Q1} or
 *       {@code Q2} completes abruptly, {@code P} is not reached in either program (JLS 14.2, 14.9).
 *       The stage also checks what the model does not see: {@code P} declares no local (whose scope
 *       would grow), and mentions no name declared in either branch (which would bind to something
 *       else after the move). The {@code if} has no label, so no {@code break} in {@code Q1} or
 *       {@code Q2} can jump to just after it.
 *   <li><b>Prefix.</b> {@code if (e) { P; Q1 } else { P; Q2 }} becomes {@code P; if (e) { Q1 } else
 *       { Q2 }}. The model {@code ExtractPrefixCorrect} (closed automatically) requires that {@code
 *       e} and {@code P} do not write what the other reads or writes, and that at most one of them
 *       completes abruptly. The stage requires more: {@code e} is local and writes nothing ({@link
 *       LocalEffects}), so it has no effect and cannot throw, and {@code P} does not assign,
 *       increment or declare a name {@code e} reads, so {@code e} has the same value before and
 *       after {@code P}. Then evaluating {@code e} before or after {@code P} cannot be observed.
 *       The model also asks that {@code P} write nothing observed afterwards, a condition this
 *       stage does not need under its stronger condition on {@code e}. {@code P} declares no local,
 *       and the {@code if} has no label.
 * </ol>
 *
 * <p>The two copies of {@code P} must be structurally equal. Moving them out of both branches
 * removes one execution of {@code P} from each path through the {@code if}, and adds one before or
 * after it, so {@code P} runs exactly as often as before: the external calls of {@code P} happen in
 * the same order relative to everything else.
 */
final class ConsolidateFragments {

  private static final NormalFormCheck.Rule RULE =
      new NormalFormCheck.Rule() {
        @Override
        public int normalize(CtCompilationUnit unit, Deadline deadline)
            throws DeadlineExceededException {
          return extractAll(unit, deadline);
        }

        @Override
        public String nothingApplied() {
          return "no duplicate fragment could be moved out of a conditional";
        }

        @Override
        public String differenceContext(int stepsOriginal, int stepsRefactored) {
          return "after moving " + stepsOriginal + " + " + stepsRefactored + " fragment(s)";
        }

        @Override
        public String provedDetail(int stepsOriginal, int stepsRefactored) {
          return "equal after moving "
              + stepsOriginal
              + " duplicate fragment(s) out of conditionals in the original and "
              + stepsRefactored
              + " in the refactored program";
        }
      };

  private ConsolidateFragments() {}

  static StageResult check(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return NormalFormCheck.run(request, deadline, RULE);
  }

  /**
   * Moves duplicate fragments out of conditionals until no rewrite applies.
   *
   * @return the number of fragments moved
   */
  static int extractAll(CtCompilationUnit unit, Deadline deadline)
      throws DeadlineExceededException {
    int moved = 0;
    while (true) {
      deadline.check();
      if (!extractFirst(unit)) {
        return moved;
      }
      moved++;
    }
  }

  private static boolean extractFirst(CtCompilationUnit unit) {
    // A compilation unit's declared types are a derived property, which Spoon's scanner does not
    // descend into; scan each type.
    List<CtIf> ifs = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      ifs.addAll(type.getElements(new TypeFilter<>(CtIf.class)));
    }
    for (CtIf statement : ifs) {
      RewriteStep step = postfix(statement);
      if (step == null) {
        step = prefix(statement);
      }
      if (step != null) {
        step.apply();
        return true;
      }
    }
    return false;
  }

  /** Every applicable move, in source order; per {@code if}: postfix, then prefix. */
  private static List<RewriteStep> allSteps(CtCompilationUnit unit) {
    List<CtIf> ifs = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      ifs.addAll(type.getElements(new TypeFilter<>(CtIf.class)));
    }
    List<RewriteStep> steps = new ArrayList<>();
    for (CtIf statement : ifs) {
      RewriteStep postfix = postfix(statement);
      if (postfix != null) {
        steps.add(postfix);
      }
      RewriteStep prefix = prefix(statement);
      if (prefix != null) {
        steps.add(prefix);
      }
    }
    return steps;
  }

  /** The rule for the combined search: one step per applicable move. */
  static final RewriteRule REWRITE_RULE =
      new RewriteRule() {
        @Override
        public String id() {
          return "consolidate-fragments";
        }

        @Override
        public List<RewriteStep> steps(CtCompilationUnit unit) {
          return allSteps(unit);
        }
      };

  /** {@code if (e) { Q1; P } else { Q2; P }} to {@code if (e) { Q1 } else { Q2 } P}. */
  private static @Nullable RewriteStep postfix(CtIf statement) {
    CtBlock<?> thenBlock = branch(statement.getThenStatement());
    CtBlock<?> elseBlock = branch(statement.getElseStatement());
    if (statement.getLabel() != null
        || thenBlock == null
        || elseBlock == null
        || !(statement.getParent() instanceof CtBlock<?>)) {
      return null;
    }
    List<CtStatement> thenStatements = thenBlock.getStatements();
    List<CtStatement> elseStatements = elseBlock.getStatements();
    if (thenStatements.isEmpty() || elseStatements.isEmpty()) {
      return null;
    }
    CtStatement thenLast = thenStatements.get(thenStatements.size() - 1);
    CtStatement elseLast = elseStatements.get(elseStatements.size() - 1);
    if (!isMovable(thenLast, elseLast)) {
      return null;
    }
    Set<String> mentioned = LocalEffects.mentionedNames(thenLast);
    for (CtBlock<?> block : List.of(thenBlock, elseBlock)) {
      for (CtStatement other : block.getStatements()) {
        if (other != thenLast && other != elseLast && declaresAnyOf(other, mentioned)) {
          return null;
        }
      }
    }
    return new RewriteStep(
        "move the common last statement out of the if" + Positions.at(statement),
        () -> {
          CtStatement moved = thenLast.clone();
          thenLast.delete();
          elseLast.delete();
          statement.insertAfter(moved);
        });
  }

  /** {@code if (e) { P; Q1 } else { P; Q2 }} to {@code P; if (e) { Q1 } else { Q2 }}. */
  private static @Nullable RewriteStep prefix(CtIf statement) {
    CtBlock<?> thenBlock = branch(statement.getThenStatement());
    CtBlock<?> elseBlock = branch(statement.getElseStatement());
    if (statement.getLabel() != null
        || thenBlock == null
        || elseBlock == null
        || !(statement.getParent() instanceof CtBlock<?>)) {
      return null;
    }
    List<CtStatement> thenStatements = thenBlock.getStatements();
    List<CtStatement> elseStatements = elseBlock.getStatements();
    if (thenStatements.isEmpty() || elseStatements.isEmpty()) {
      return null;
    }
    CtStatement thenFirst = thenStatements.get(0);
    CtStatement elseFirst = elseStatements.get(0);
    if (!isMovable(thenFirst, elseFirst)) {
      return null;
    }
    Set<String> conditionReads = LocalEffects.readsOfPureExpression(statement.getCondition());
    if (conditionReads == null
        || !LocalEffects.disjoint(conditionReads, LocalEffects.writtenNames(thenFirst))) {
      return null;
    }
    return new RewriteStep(
        "move the common first statement out of the if" + Positions.at(statement),
        () -> {
          CtStatement moved = thenFirst.clone();
          thenFirst.delete();
          elseFirst.delete();
          statement.insertBefore(moved);
        });
  }

  /** The two copies are structurally equal and the statement declares no local of its own. */
  private static boolean isMovable(CtStatement first, CtStatement second) {
    return !(first instanceof CtLocalVariable<?>)
        && !(first instanceof CtType<?>)
        && StructuralComparator.firstDifference(first, second).isEmpty();
  }

  /** True if {@code statement} declares a variable with one of the given names. */
  private static boolean declaresAnyOf(CtStatement statement, Set<String> names) {
    for (CtVariable<?> variable : statement.getElements(new TypeFilter<>(CtVariable.class))) {
      if (names.contains(variable.getSimpleName())) {
        return true;
      }
    }
    return false;
  }

  /** A branch as a block; Spoon wraps a branch written without braces in an implicit block. */
  private static @Nullable CtBlock<?> branch(@Nullable CtStatement statement) {
    return statement instanceof CtBlock<?> block ? block : null;
  }
}
