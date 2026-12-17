package reu.verifier.stage1;

import java.util.HashSet;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtArrayWrite;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtConditional;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldAccess;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtOperatorAssignment;
import spoon.reflect.code.CtStatement;
import spoon.reflect.code.CtUnaryOperator;
import spoon.reflect.code.CtVariableAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.CtVariableWrite;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.declaration.ModifierKind;
import spoon.reflect.reference.CtVariableReference;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The effects of <em>local</em> statements and expressions: code that reads and writes only local
 * variables and parameters of an explicitly declared primitive type, makes no call, creates
 * nothing, and cannot throw. Such code is described exactly by the names it reads and writes.
 *
 * <p>Local code is built only from:
 *
 * <ul>
 *   <li>literals of primitive type;
 *   <li>reads and writes of locals and parameters whose declared type is primitive (not {@code
 *       var}, not varargs), so no unboxing, no null check and no field;
 *   <li>unary operators, including increments of such locals;
 *   <li>binary operators except {@code /}, {@code %} (division by zero) and {@code instanceof};
 *   <li>the conditional operator;
 *   <li>assignments to such locals, and compound assignments except {@code /=} and {@code %=}.
 * </ul>
 *
 * <p>Casts are excluded. With primitive operands no operator above can throw (JLS 15.15 to 15.26;
 * only integer division and remainder do), and none calls a method or touches the heap. Variables
 * are identified by name: in one method body, outside lambdas and local classes (excluded by {@link
 * ConstructGuard}), a local or parameter cannot be shadowed by another, so two references with the
 * same name in statements of the same block refer to the same variable.
 */
final class LocalEffects {

  /**
   * The names a local statement or expression reads and writes, and the name it declares (a
   * declaration counts as a write of its name).
   */
  record Effects(Set<String> reads, Set<String> writes, @Nullable String declared) {

    /** True if executing this and {@code other} in either order has the same effect. */
    boolean commutesWith(Effects other) {
      return disjoint(writes, other.reads)
          && disjoint(writes, other.writes)
          && disjoint(other.writes, reads);
    }
  }

  private LocalEffects() {}

  /** The effects of a local statement, or null if it is not one. */
  static @Nullable Effects ofStatement(CtStatement statement) {
    if (statement.getLabel() != null) {
      return null;
    }
    Set<String> reads = new HashSet<>();
    Set<String> writes = new HashSet<>();
    if (statement instanceof CtLocalVariable<?> declaration) {
      if (!declaration.getAnnotations().isEmpty() || CertainTypes.localType(declaration) == null) {
        return null;
      }
      for (ModifierKind modifier : declaration.getModifiers()) {
        if (modifier != ModifierKind.FINAL) {
          return null;
        }
      }
      CtExpression<?> initializer = declaration.getDefaultExpression();
      if (initializer != null && !collect(initializer, reads, writes)) {
        return null;
      }
      writes.add(declaration.getSimpleName());
      return new Effects(Set.copyOf(reads), Set.copyOf(writes), declaration.getSimpleName());
    }
    if (statement instanceof CtAssignment<?, ?> || isIncrementOrDecrement(statement)) {
      if (!collect((CtExpression<?>) statement, reads, writes)) {
        return null;
      }
      return new Effects(Set.copyOf(reads), Set.copyOf(writes), null);
    }
    return null;
  }

  /**
   * The names a local expression reads, if it also writes nothing; null if it is not local or
   * writes something.
   */
  static @Nullable Set<String> readsOfPureExpression(CtExpression<?> expression) {
    Set<String> reads = new HashSet<>();
    Set<String> writes = new HashSet<>();
    if (!collect(expression, reads, writes) || !writes.isEmpty()) {
      return null;
    }
    return Set.copyOf(reads);
  }

  /**
   * Every variable name {@code element} mentions: the names of variable references (local,
   * parameter or field) and of variables it declares.
   */
  static Set<String> mentionedNames(CtElement element) {
    Set<String> names = new HashSet<>();
    for (CtVariableReference<?> reference :
        element.getElements(new TypeFilter<>(CtVariableReference.class))) {
      names.add(reference.getSimpleName());
    }
    for (CtVariable<?> variable : element.getElements(new TypeFilter<>(CtVariable.class))) {
      names.add(variable.getSimpleName());
    }
    return names;
  }

  /**
   * Every variable name {@code element} may write: the targets of assignments to variables (locals,
   * parameters and fields), the variable operands of increments and decrements, and the variables
   * it declares. A local or parameter can be written only through one of these; array stores write
   * the heap, not the array variable or the index.
   */
  static Set<String> writtenNames(CtElement element) {
    Set<String> names = new HashSet<>();
    for (CtVariableWrite<?> write : element.getElements(new TypeFilter<>(CtVariableWrite.class))) {
      if (!(write instanceof CtArrayWrite<?>)) {
        names.add(write.getVariable().getSimpleName());
      }
    }
    for (CtUnaryOperator<?> unary : element.getElements(new TypeFilter<>(CtUnaryOperator.class))) {
      if (isIncrementOrDecrement(unary.getKind())
          && unary.getOperand() instanceof CtVariableAccess<?> operand
          && !(operand instanceof CtArrayWrite<?>)) {
        names.add(operand.getVariable().getSimpleName());
      }
    }
    for (CtVariable<?> variable : element.getElements(new TypeFilter<>(CtVariable.class))) {
      names.add(variable.getSimpleName());
    }
    return names;
  }

  static boolean disjoint(Set<String> left, Set<String> right) {
    for (String name : left) {
      if (right.contains(name)) {
        return false;
      }
    }
    return true;
  }

  /** Adds the names {@code e} reads and writes; false if {@code e} is not local code. */
  private static boolean collect(CtExpression<?> e, Set<String> reads, Set<String> writes) {
    if (!e.getTypeCasts().isEmpty()) {
      return false;
    }
    if (e instanceof CtLiteral<?> literal) {
      return CertainTypes.of(literal) != null;
    }
    if (e instanceof CtVariableRead<?> read) {
      String name = primitiveLocal(read);
      if (name == null) {
        return false;
      }
      reads.add(name);
      return true;
    }
    if (e instanceof CtUnaryOperator<?> unary) {
      if (isIncrementOrDecrement(unary.getKind())) {
        if (!(unary.getOperand() instanceof CtVariableAccess<?> operand)) {
          return false;
        }
        String name = primitiveLocal(operand);
        if (name == null || !unary.getOperand().getTypeCasts().isEmpty()) {
          return false;
        }
        reads.add(name);
        writes.add(name);
        return true;
      }
      return collect(unary.getOperand(), reads, writes);
    }
    if (e instanceof CtBinaryOperator<?> binary) {
      BinaryOperatorKind kind = binary.getKind();
      if (kind == BinaryOperatorKind.DIV
          || kind == BinaryOperatorKind.MOD
          || kind == BinaryOperatorKind.INSTANCEOF) {
        return false;
      }
      return collect(binary.getLeftHandOperand(), reads, writes)
          && collect(binary.getRightHandOperand(), reads, writes);
    }
    if (e instanceof CtConditional<?> conditional) {
      return collect(conditional.getCondition(), reads, writes)
          && collect(conditional.getThenExpression(), reads, writes)
          && collect(conditional.getElseExpression(), reads, writes);
    }
    if (e instanceof CtAssignment<?, ?> assignment) {
      if (assignment instanceof CtOperatorAssignment<?, ?> compound) {
        BinaryOperatorKind kind = compound.getKind();
        if (kind == BinaryOperatorKind.DIV || kind == BinaryOperatorKind.MOD) {
          return false;
        }
      }
      if (!(assignment.getAssigned() instanceof CtVariableWrite<?> target)
          || !target.getTypeCasts().isEmpty()) {
        return false;
      }
      String name = primitiveLocal(target);
      if (name == null) {
        return false;
      }
      if (assignment instanceof CtOperatorAssignment<?, ?>) {
        reads.add(name);
      }
      writes.add(name);
      return collect(assignment.getAssignment(), reads, writes);
    }
    return false;
  }

  /** The name of the local or parameter {@code access} refers to, if its type is primitive. */
  private static @Nullable String primitiveLocal(CtVariableAccess<?> access) {
    if (access instanceof CtFieldAccess<?>) {
      return null;
    }
    CtVariable<?> variable = access.getVariable().getDeclaration();
    if (!(variable instanceof CtLocalVariable<?> || variable instanceof CtParameter<?>)
        || CertainTypes.localType(variable) == null) {
      return null;
    }
    return variable.getSimpleName();
  }

  private static boolean isIncrementOrDecrement(CtStatement statement) {
    return statement instanceof CtUnaryOperator<?> unary && isIncrementOrDecrement(unary.getKind());
  }

  private static boolean isIncrementOrDecrement(UnaryOperatorKind kind) {
    return kind == UnaryOperatorKind.PREINC
        || kind == UnaryOperatorKind.PREDEC
        || kind == UnaryOperatorKind.POSTINC
        || kind == UnaryOperatorKind.POSTDEC;
  }
}
