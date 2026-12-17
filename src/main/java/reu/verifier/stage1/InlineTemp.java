package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtArrayRead;
import spoon.reflect.code.CtArrayWrite;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtBlock;
import spoon.reflect.code.CtConditional;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldAccess;
import spoon.reflect.code.CtFieldWrite;
import spoon.reflect.code.CtIf;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtNewArray;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtReturn;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtSuperAccess;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.code.CtUnaryOperator;
import spoon.reflect.code.CtVariableAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.CtVariableWrite;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.declaration.ModifierKind;
import spoon.reflect.path.CtRole;
import spoon.reflect.reference.CtLocalVariableReference;
import spoon.reflect.reference.CtReference;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The Inline Temp normalizer: {@code int x = e; U[x];} becomes {@code U[e];}.
 *
 * <p>Each step is an instance of the KeY/REFINITY model {@code M-main}, case {@code W2}, of the
 * Inline Temp proof package ({@code key-refinity-reproduction/2-inline-temp}). There, {@code x = e;
 * Mid; h = x; Upost;} becomes {@code Mid; h = e; Upost;}, where {@code Mid} is everything evaluated
 * between the definition of {@code x} and the hole, and {@code Upost} everything after it. A step
 * is taken only when the code below establishes every condition of that model:
 *
 * <ul>
 *   <li>The statement after the declaration is the use: no statement runs between them, so {@code
 *       Mid} is the part of that statement evaluated before the hole.
 *   <li>{@code Mid} contains only literals, {@code this}, type names and reads of local variables
 *       and parameters that {@code e} does not assign (primitive-typed where the value is used, so
 *       no unboxing). Such code completes normally, writes nothing and reads no location that
 *       {@code e} writes. This is case {@code W2}, so {@code e} may throw and have side effects.
 *   <li>The hole is evaluated exactly once: its path to the statement passes only through operands
 *       and arguments that Java evaluates unconditionally, left to right (JLS 15.7), and never
 *       through {@code &&}, {@code ||}, the branches of {@code ?:}, loops or instance creation.
 *   <li>{@code x} has exactly one reference, a read, so {@code Mid} and {@code Upost} neither read
 *       nor write it, and it is dead afterwards. {@code h} is the hole itself.
 * </ul>
 *
 * <p>The model treats {@code e} as an abstract {@code int} expression; the source-level side
 * conditions outside the model are also checked here. {@code x} is declared {@code int} and {@code
 * e} certainly has type {@code int} ({@link CertainTypes}), so no conversion is added or removed.
 * The constancy of the hole is unchanged: either {@code x} is {@code final} (so {@code x} is a
 * constant variable exactly when {@code e} is a constant expression), or {@code e} is certainly not
 * a constant expression. Moving {@code e} into the next statement of the same block cannot change
 * what its names refer to, except through a variable declared by that statement, so that case
 * requires {@code e} not to mention the declared name.
 *
 * <p>Because {@code Mid} makes no calls and {@code e} runs exactly once in both programs, the
 * sequence of external calls is also unchanged, which the KeY model does not observe by itself.
 */
final class InlineTemp {

  private InlineTemp() {}

  /**
   * Inlines eligible temporaries until none is left, first in source order each time.
   *
   * @return the number of temporaries inlined
   */
  static int inlineAll(CtCompilationUnit unit, Deadline deadline) throws DeadlineExceededException {
    int inlined = 0;
    while (true) {
      deadline.check();
      Step step = firstStep(unit);
      if (step == null) {
        return inlined;
      }
      step.apply();
      inlined++;
    }
  }

  /** One inlining: replace {@code read} by a copy of the declaration's initializer. */
  private record Step(CtLocalVariable<?> declaration, CtVariableRead<?> read, CtExpression<?> e) {
    void apply() {
      read.replace(e.clone());
      declaration.delete();
    }
  }

  private static @Nullable Step firstStep(CtCompilationUnit unit) {
    List<Step> all = allSteps(unit);
    return all.isEmpty() ? null : all.get(0);
  }

  /** Every eligible temporary, in source order (blocks in scan order, then statements). */
  private static List<Step> allSteps(CtCompilationUnit unit) {
    // A compilation unit's declared types are a derived property, which Spoon's scanner does not
    // descend into; scan each type.
    List<CtBlock<?>> blocks = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      blocks.addAll(type.getElements(new TypeFilter<>(CtBlock.class)));
    }
    List<Step> steps = new ArrayList<>();
    for (CtBlock<?> block : blocks) {
      List<CtStatement> statements = block.getStatements();
      for (int i = 0; i + 1 < statements.size(); i++) {
        if (statements.get(i) instanceof CtLocalVariable<?> declaration) {
          Step step = stepFor(block, declaration, statements.get(i + 1));
          if (step != null) {
            steps.add(step);
          }
        }
      }
    }
    return steps;
  }

  /** The rule for the combined search: one step per eligible temporary. */
  static final RewriteRule REWRITE_RULE =
      new RewriteRule() {
        @Override
        public String id() {
          return "inline-temp";
        }

        @Override
        public List<RewriteStep> steps(CtCompilationUnit unit) {
          List<RewriteStep> steps = new ArrayList<>();
          for (Step step : allSteps(unit)) {
            steps.add(
                new RewriteStep(
                    "inline "
                        + step.declaration().getSimpleName()
                        + Positions.at(step.declaration()),
                    step::apply));
          }
          return steps;
        }
      };

  /** The step for {@code declaration} if every condition holds, else {@code null}. */
  private static @Nullable Step stepFor(
      CtBlock<?> block, CtLocalVariable<?> declaration, CtStatement next) {
    CtExpression<?> e = declaration.getDefaultExpression();
    if (e == null
        || declaration.isInferred()
        || !"int".equals(CertainTypes.localType(declaration))
        || !"int".equals(CertainTypes.of(e))
        || !declaration.getAnnotations().isEmpty()
        || declaration.getLabel() != null
        || next.getLabel() != null) {
      return null;
    }
    for (ModifierKind modifier : declaration.getModifiers()) {
      if (modifier != ModifierKind.FINAL) {
        return null;
      }
    }
    if (!declaration.hasModifier(ModifierKind.FINAL) && !definitelyNotConstant(e)) {
      return null;
    }

    CtVariableRead<?> use = singleUse(block, declaration);
    if (use == null || !use.getTypeCasts().isEmpty()) {
      return null;
    }
    Set<CtVariable<?>> written = new HashSet<>();
    if (!collectLocalWrites(e, written)) {
      return null;
    }
    List<CtExpression<?>> numericBefore = new ArrayList<>();
    List<CtExpression<?>> referenceBefore = new ArrayList<>();
    if (!holePathIsUnconditional(use, next, numericBefore, referenceBefore)) {
      return null;
    }
    for (CtExpression<?> before : numericBefore) {
      if (!isInert(before, written, true)) {
        return null;
      }
    }
    for (CtExpression<?> before : referenceBefore) {
      if (!isInert(before, written, false)) {
        return null;
      }
    }
    if (next instanceof CtLocalVariable<?> declared && mentions(e, declared.getSimpleName())) {
      return null;
    }
    return new Step(declaration, use, e);
  }

  /** The only reference to {@code declaration} in its block, if it is a read; else null. */
  private static @Nullable CtVariableRead<?> singleUse(
      CtBlock<?> block, CtLocalVariable<?> declaration) {
    String name = declaration.getSimpleName();
    CtVariableAccess<?> found = null;
    for (CtVariableAccess<?> access : block.getElements(new TypeFilter<>(CtVariableAccess.class))) {
      if (access instanceof CtFieldAccess<?>
          || !(access.getVariable() instanceof CtLocalVariableReference<?>)
          || !access.getVariable().getSimpleName().equals(name)) {
        continue;
      }
      CtVariable<?> target = access.getVariable().getDeclaration();
      if (target == null) {
        return null; // a same-named reference we cannot bind: give up
      }
      if (target != declaration) {
        continue;
      }
      if (found != null) {
        return null; // more than one use
      }
      found = access;
    }
    return found instanceof CtVariableRead<?> read ? read : null;
  }

  /**
   * Adds the local variables and parameters that {@code e} assigns. Returns false if an assigned
   * variable cannot be resolved.
   */
  private static boolean collectLocalWrites(CtExpression<?> e, Set<CtVariable<?>> written) {
    for (CtVariableWrite<?> write : e.getElements(new TypeFilter<>(CtVariableWrite.class))) {
      if (write instanceof CtFieldWrite<?> || write instanceof CtArrayWrite<?>) {
        continue;
      }
      CtVariable<?> variable = write.getVariable().getDeclaration();
      if (variable == null) {
        return false;
      }
      written.add(variable);
    }
    for (CtUnaryOperator<?> unary : e.getElements(new TypeFilter<>(CtUnaryOperator.class))) {
      if (isIncrementOrDecrement(unary.getKind())
          && unary.getOperand() instanceof CtVariableAccess<?> access
          && !(access instanceof CtFieldAccess<?>)) {
        CtVariable<?> variable = access.getVariable().getDeclaration();
        if (variable == null) {
          return false;
        }
        written.add(variable);
      }
    }
    return true;
  }

  /**
   * Walks from the hole to its statement. Each step must be a position that Java evaluates exactly
   * once, after the operands to its left. Those operands are collected: {@code numericBefore} where
   * their value is used as a value (and could be unboxed), {@code referenceBefore} where only a
   * reference is taken.
   */
  private static boolean holePathIsUnconditional(
      CtExpression<?> hole,
      CtStatement statement,
      List<CtExpression<?>> numericBefore,
      List<CtExpression<?>> referenceBefore) {
    CtElement child = hole;
    while (child != statement) {
      CtElement parent = child.getParent();
      CtRole role = child.getRoleInParent();
      if (parent == null || role == null) {
        return false;
      }
      if (parent instanceof CtBinaryOperator<?> binary) {
        if (role == CtRole.RIGHT_OPERAND) {
          if (binary.getKind() == BinaryOperatorKind.AND
              || binary.getKind() == BinaryOperatorKind.OR) {
            return false;
          }
          numericBefore.add(binary.getLeftHandOperand());
        } else if (role != CtRole.LEFT_OPERAND) {
          return false;
        }
      } else if (parent instanceof CtUnaryOperator<?> unary) {
        if (role != CtRole.EXPRESSION || isIncrementOrDecrement(unary.getKind())) {
          return false;
        }
      } else if (parent instanceof CtConditional<?>) {
        if (role != CtRole.CONDITION) {
          return false;
        }
      } else if (parent instanceof CtInvocation<?> invocation) {
        if (role == CtRole.ARGUMENT) {
          CtExpression<?> target = invocation.getTarget();
          if (target != null
              && !(target instanceof CtThisAccess<?>)
              && !(target instanceof CtSuperAccess<?>)
              && !(target instanceof CtTypeAccess<?>)) {
            referenceBefore.add(target);
          }
          for (CtExpression<?> argument : invocation.getArguments()) {
            if (argument == child) {
              break;
            }
            numericBefore.add(argument);
          }
        } else if (role != CtRole.TARGET) {
          return false;
        }
      } else if (parent instanceof CtArrayRead<?> array) {
        if (role == CtRole.EXPRESSION) {
          referenceBefore.add(array.getTarget());
        } else if (role != CtRole.TARGET) {
          return false;
        }
      } else if (parent instanceof CtOperatorAssignment<?, ?> compound) {
        // y op= U[x]: y is read before the right-hand side; only a primitive local or parameter.
        if (role != CtRole.ASSIGNMENT
            || !(compound.getAssigned() instanceof CtVariableWrite<?> target)
            || target instanceof CtFieldWrite<?>
            || target instanceof CtArrayWrite<?>) {
          return false;
        }
        numericBefore.add(compound.getAssigned());
      } else if (parent instanceof CtAssignment<?, ?> assignment) {
        if (role != CtRole.ASSIGNMENT
            || !assignedEvaluatesOnlyInert(assignment, referenceBefore, numericBefore)) {
          return false;
        }
      } else if (parent instanceof CtReturn<?>
          || parent instanceof CtLocalVariable<?>
          || parent instanceof CtIf) {
        if (parent != statement
            || !(role == CtRole.EXPRESSION
                || role == CtRole.DEFAULT_EXPRESSION
                || role == CtRole.CONDITION)) {
          return false;
        }
      } else {
        // Loops, instance and array creation, switch, assert, lambda bodies, and everything else.
        return false;
      }
      child = parent;
    }
    return true;
  }

  /**
   * In {@code lhs = U[x]}, the left-hand side's subexpressions are evaluated before the right-hand
   * side (JLS 15.26.1); the null and bounds checks come after it.
   */
  private static boolean assignedEvaluatesOnlyInert(
      CtAssignment<?, ?> assignment,
      List<CtExpression<?>> referenceBefore,
      List<CtExpression<?>> numericBefore) {
    CtExpression<?> assigned = assignment.getAssigned();
    if (assigned instanceof CtFieldWrite<?> field) {
      CtExpression<?> target = field.getTarget();
      if (target != null
          && !(target instanceof CtThisAccess<?>)
          && !(target instanceof CtTypeAccess<?>)) {
        referenceBefore.add(target);
      }
      return true;
    }
    if (assigned instanceof CtArrayWrite<?> array) {
      referenceBefore.add(array.getTarget());
      numericBefore.add(array.getIndexExpression());
      return true;
    }
    return assigned instanceof CtVariableWrite<?>;
  }

  /**
   * True if evaluating {@code expression} cannot throw, writes nothing, calls nothing, and reads no
   * local that {@code e} writes. {@code asValue}: its value is used as an operand or argument, so a
   * variable read must be of primitive type (an unboxing could throw).
   */
  private static boolean isInert(
      CtExpression<?> expression, Set<CtVariable<?>> writtenByE, boolean asValue) {
    if (!expression.getTypeCasts().isEmpty()) {
      return false;
    }
    if (expression instanceof CtLiteral<?> || expression instanceof CtThisAccess<?>) {
      return true;
    }
    if (expression instanceof CtVariableAccess<?> access && !(access instanceof CtFieldAccess<?>)) {
      CtVariable<?> variable = access.getVariable().getDeclaration();
      if (!(variable instanceof CtLocalVariable<?> || variable instanceof CtParameter<?>)
          || writtenByE.contains(variable)) {
        return false;
      }
      return !asValue || CertainTypes.localType(variable) != null;
    }
    if (expression instanceof CtUnaryOperator<?> unary
        && (unary.getKind() == UnaryOperatorKind.NEG
            || unary.getKind() == UnaryOperatorKind.POS
            || unary.getKind() == UnaryOperatorKind.COMPL
            || unary.getKind() == UnaryOperatorKind.NOT)) {
      return isInert(unary.getOperand(), writtenByE, true);
    }
    return false;
  }

  /**
   * True if {@code e} cannot be a constant expression (JLS 15.29): it contains a call, an
   * assignment, an increment, an array access, an instance or array creation, or a read of a local,
   * parameter or field that is not declared {@code final} (only final variables can be constant).
   */
  static boolean definitelyNotConstant(CtExpression<?> e) {
    for (CtElement element : e.getElements(new TypeFilter<>(CtElement.class))) {
      if (element instanceof CtInvocation<?>
          || element instanceof CtConstructorCall<?>
          || element instanceof CtNewArray<?>
          || element instanceof CtAssignment<?, ?>
          || element instanceof CtArrayRead<?>
          || (element instanceof CtUnaryOperator<?> unary
              && isIncrementOrDecrement(unary.getKind()))) {
        return true;
      }
      if (element instanceof CtVariableRead<?> read) {
        CtVariable<?> variable = read.getVariable().getDeclaration();
        if (variable == null && read instanceof CtFieldAccess<?> field) {
          CtField<?> declaration = field.getVariable().getFieldDeclaration();
          variable = declaration;
        }
        if (variable != null && !variable.hasModifier(ModifierKind.FINAL)) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean mentions(CtExpression<?> e, String name) {
    for (CtReference reference : e.getElements(new TypeFilter<>(CtReference.class))) {
      if (name.equals(reference.getSimpleName())) {
        return true;
      }
    }
    return false;
  }

  private static boolean isIncrementOrDecrement(UnaryOperatorKind kind) {
    return kind == UnaryOperatorKind.PREINC
        || kind == UnaryOperatorKind.PREDEC
        || kind == UnaryOperatorKind.POSTINC
        || kind == UnaryOperatorKind.POSTDEC;
  }
}
