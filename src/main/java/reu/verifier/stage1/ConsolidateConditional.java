package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtBlock;
import spoon.reflect.code.CtBreak;
import spoon.reflect.code.CtContinue;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtIf;
import spoon.reflect.code.CtReturn;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtThrow;
import spoon.reflect.code.CtYieldStatement;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtType;
import spoon.reflect.factory.Factory;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The Consolidate Conditional Expression normalizer: conditions that guard the same statement are
 * merged into one condition. Three rewrites are applied until none is left, each time to the first
 * place in source order:
 *
 * <ol>
 *   <li><b>Nested.</b> {@code if (a) { if (b) S }} becomes {@code if (a && b) S}. This is the
 *       KeY/REFINITY model {@code ConsolidateConditionalExpression/Correct}, {@code ANDs} (closed
 *       automatically), which has no side condition: {@code a} and {@code b} may have any effects,
 *       and {@code &&} evaluates {@code b} exactly when the outer {@code if} would (JLS 15.23).
 *   <li><b>Sequential.</b> {@code if (a) S; if (b) S;} becomes {@code if (a || b) S}, where {@code
 *       S} always returns or throws. This is the model's {@code ORs} case (closed automatically),
 *       whose condition is exactly that {@code S} always completes by a return or an exception;
 *       then the second test runs only when {@code a} is false, as the right operand of {@code ||}
 *       does (JLS 15.24).
 *   <li><b>Else-if.</b> {@code if (a) S else if (b) S} becomes {@code if (a || b) S}, under the
 *       same condition on {@code S}. When {@code S} always returns or throws, {@code if (a) S else
 *       T} and {@code if (a) S; T} behave the same (JLS 14.9.2), which reduces this to the
 *       sequential case.
 * </ol>
 *
 * <p>Neither {@code if} may have a label (a {@code break} to it would change meaning), the merged
 * statements {@code S} must be structurally equal, and the {@code if} statements involved must have
 * no {@code else} other than the one being merged. {@code S} "always returns or throws" is checked
 * syntactically: it is a {@code return} or {@code throw}, or a block whose last statement is one,
 * with no {@code break}, {@code continue} or {@code yield} anywhere inside. Such a block cannot
 * complete normally (JLS 14.22) and cannot complete by a jump other than a return.
 */
final class ConsolidateConditional {

  private static final NormalFormCheck.Rule RULE =
      new NormalFormCheck.Rule() {
        @Override
        public int normalize(CtCompilationUnit unit, Deadline deadline)
            throws DeadlineExceededException {
          return mergeAll(unit, deadline);
        }

        @Override
        public String nothingApplied() {
          return "no conditions could be merged";
        }

        @Override
        public String differenceContext(int stepsOriginal, int stepsRefactored) {
          return "after merging " + stepsOriginal + " + " + stepsRefactored + " condition(s)";
        }

        @Override
        public String provedDetail(int stepsOriginal, int stepsRefactored) {
          return "equal after merging "
              + stepsOriginal
              + " condition(s) in the original and "
              + stepsRefactored
              + " in the refactored program";
        }
      };

  private ConsolidateConditional() {}

  static StageResult check(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return NormalFormCheck.run(request, deadline, RULE);
  }

  /**
   * Merges conditions until no rewrite applies.
   *
   * @return the number of merges
   */
  static int mergeAll(CtCompilationUnit unit, Deadline deadline) throws DeadlineExceededException {
    int merged = 0;
    while (true) {
      deadline.check();
      if (!mergeFirst(unit)) {
        return merged;
      }
      merged++;
    }
  }

  private static boolean mergeFirst(CtCompilationUnit unit) {
    List<RewriteStep> steps = allSteps(unit);
    if (steps.isEmpty()) {
      return false;
    }
    steps.get(0).apply();
    return true;
  }

  /** Every applicable merge, in source order; per {@code if}: nested, else-if, sequential. */
  private static List<RewriteStep> allSteps(CtCompilationUnit unit) {
    // A compilation unit's declared types are a derived property, which Spoon's scanner does not
    // descend into; scan each type.
    List<CtIf> ifs = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      ifs.addAll(type.getElements(new TypeFilter<>(CtIf.class)));
    }
    List<RewriteStep> steps = new ArrayList<>();
    for (CtIf statement : ifs) {
      for (RewriteStep step :
          new RewriteStep[] {nested(statement), elseIf(statement), withNext(statement)}) {
        if (step != null) {
          steps.add(step);
        }
      }
    }
    return steps;
  }

  /** The rule for the combined search: one step per applicable merge. */
  static final RewriteRule REWRITE_RULE =
      new RewriteRule() {
        @Override
        public String id() {
          return "consolidate-conditional";
        }

        @Override
        public List<RewriteStep> steps(CtCompilationUnit unit) {
          return allSteps(unit);
        }
      };

  /** {@code if (a) { if (b) S }} to {@code if (a && b) S}. */
  private static @Nullable RewriteStep nested(CtIf outer) {
    if (!isPlainIf(outer)) {
      return null;
    }
    CtStatement only = onlyStatement(outer.getThenStatement());
    if (!(only instanceof CtIf inner) || !isPlainIf(inner)) {
      return null;
    }
    CtStatement body = inner.getThenStatement();
    if (body == null) {
      return null;
    }
    return new RewriteStep(
        "merge nested if" + Positions.at(outer) + " with &&",
        () -> {
          outer.setCondition(combine(outer, BinaryOperatorKind.AND, inner.getCondition()));
          outer.setThenStatement(body.clone());
        });
  }

  /** {@code if (a) S else if (b) S} to {@code if (a || b) S}, if S always returns or throws. */
  private static @Nullable RewriteStep elseIf(CtIf outer) {
    CtStatement elseStatement = outer.getElseStatement();
    if (outer.getLabel() != null || elseStatement == null) {
      return null;
    }
    CtStatement only = onlyStatement(elseStatement);
    if (!(only instanceof CtIf inner) || !isPlainIf(inner)) {
      return null;
    }
    if (!sameAbruptBody(outer.getThenStatement(), inner.getThenStatement())) {
      return null;
    }
    return new RewriteStep(
        "merge else-if" + Positions.at(outer) + " with ||",
        () -> {
          outer.setCondition(combine(outer, BinaryOperatorKind.OR, inner.getCondition()));
          elseStatement.delete();
        });
  }

  /** {@code if (a) S; if (b) S;} to {@code if (a || b) S}, if S always returns or throws. */
  private static @Nullable RewriteStep withNext(CtIf first) {
    if (!isPlainIf(first) || !(first.getParent() instanceof CtBlock<?> block)) {
      return null;
    }
    List<CtStatement> statements = block.getStatements();
    int index = indexOf(statements, first);
    if (index < 0 || index + 1 >= statements.size()) {
      return null;
    }
    if (!(statements.get(index + 1) instanceof CtIf second) || !isPlainIf(second)) {
      return null;
    }
    if (!sameAbruptBody(first.getThenStatement(), second.getThenStatement())) {
      return null;
    }
    return new RewriteStep(
        "merge sequential if" + Positions.at(first) + " with ||",
        () -> {
          first.setCondition(combine(first, BinaryOperatorKind.OR, second.getCondition()));
          second.delete();
        });
  }

  /** An {@code if} with a condition and a then-branch, no {@code else} and no label. */
  private static boolean isPlainIf(CtIf statement) {
    return statement.getLabel() == null
        && statement.getElseStatement() == null
        && statement.getThenStatement() != null;
  }

  /** {@code first.getCondition() kind second}, as a new boolean expression. */
  private static CtExpression<Boolean> combine(
      CtIf first, BinaryOperatorKind kind, CtExpression<Boolean> second) {
    Factory factory = first.getFactory();
    CtBinaryOperator<Boolean> combined =
        factory.Code().createBinaryOperator(first.getCondition().clone(), second.clone(), kind);
    combined.setType(factory.Type().booleanPrimitiveType());
    return combined;
  }

  /** The single statement of a block, or the statement itself if it is not a block. */
  private static @Nullable CtStatement onlyStatement(@Nullable CtStatement statement) {
    if (statement instanceof CtBlock<?> block) {
      List<CtStatement> statements = block.getStatements();
      return statements.size() == 1 ? statements.get(0) : null;
    }
    return statement;
  }

  /** Both bodies are structurally equal and always return or throw. */
  private static boolean sameAbruptBody(@Nullable CtStatement left, @Nullable CtStatement right) {
    return left != null
        && right != null
        && alwaysReturnsOrThrows(left)
        && StructuralComparator.firstDifference(left, right).isEmpty();
  }

  /** See the class comment. */
  static boolean alwaysReturnsOrThrows(CtStatement statement) {
    if (!statement.getElements(new TypeFilter<>(CtBreak.class)).isEmpty()
        || !statement.getElements(new TypeFilter<>(CtContinue.class)).isEmpty()
        || !statement.getElements(new TypeFilter<>(CtYieldStatement.class)).isEmpty()) {
      return false;
    }
    CtStatement last = statement;
    if (statement instanceof CtBlock<?> block) {
      List<CtStatement> statements = block.getStatements();
      if (statements.isEmpty()) {
        return false;
      }
      last = statements.get(statements.size() - 1);
    }
    return last instanceof CtReturn<?> || last instanceof CtThrow;
  }

  private static int indexOf(List<CtStatement> statements, CtStatement statement) {
    for (int i = 0; i < statements.size(); i++) {
      if (statements.get(i) == statement) {
        return i;
      }
    }
    return -1;
  }
}
