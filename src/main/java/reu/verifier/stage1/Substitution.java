package reu.verifier.stage1;

import java.util.Set;
import spoon.reflect.code.CtArrayRead;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldAccess;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtNewArray;
import spoon.reflect.code.CtUnaryOperator;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.declaration.ModifierKind;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * When a read of a variable can be replaced by an expression that produces the variable's value,
 * without changing anything that depends on types.
 *
 * <p>Rules that substitute an expression {@code e} for a variable {@code x} (Inline Temp, and its
 * inverse Extract Variable through normalization) are justified by models that track only values:
 * the KeY/REFINITY Inline Temp model evaluates {@code e}, stores its value in {@code x} and copies
 * it to the use. Its program variables are declared {@code int}, but the proof uses no property of
 * {@code int}: nothing in the model computes with the value, so the same proof holds for any type
 * whose values are stored and copied unchanged. What the model does not see is the Java source
 * around it, where types matter in three ways. {@link #preservesTyping} establishes all three:
 *
 * <ol>
 *   <li><b>The stored value is the value of {@code e}.</b> {@code T x = e;} applies assignment
 *       conversion to {@code e}, which may widen, narrow, box or unbox it. The rule requires that
 *       {@code x} is declared with an explicit type and that {@code e} certainly has exactly that
 *       type ({@link CertainTypes#declared}, {@link CertainTypes#exact}), so the conversion is the
 *       identity. {@code float} and {@code double} are excluded: before Java 17, an expression that
 *       is not FP-strict may keep an intermediate result with an extended exponent, which storing
 *       it in a variable rounds (value set conversion, JLS 5.1.13 of Java SE 16), so the inlined
 *       expression could produce a different result.
 *   <li><b>The use sees the same static type.</b> Overload resolution, the selection of fields and
 *       static members, numeric promotion, boxing, string conversion and type inference at the use
 *       depend on the static type of the hole. A read of {@code x} has the declared type, and
 *       {@code e} has the same type, so all of them are unchanged. Type names are compared as
 *       written in the same method ({@link CertainTypes#sameExecutable}), where a name always
 *       denotes the same type: local classes, which could shadow it, are excluded by {@link
 *       ConstructGuard}.
 *   <li><b>Constant folding is unchanged.</b> Either {@code x} is {@code final}, so it is a
 *       constant variable exactly when {@code e} is a constant expression, or {@code e} is
 *       certainly not a constant expression ({@link #definitelyNotConstant}). Otherwise inlining
 *       {@code int t = 1;} into {@code ("a" + t) == "a1"} would make the comparison a compile-time
 *       constant and change its result.
 * </ol>
 *
 * <p>Everything about evaluation (order, effects, exceptions, how often {@code e} runs) is the
 * calling rule's responsibility.
 */
final class Substitution {

  /** Primitive types whose values may change when stored; see the class comment. */
  private static final Set<String> EXTENDED_EXPONENT = Set.of("float", "double");

  private Substitution() {}

  /**
   * True if a read of {@code variable}, which holds the value of {@code e}, may be replaced by
   * {@code e} without changing the stored value, the static type at the use, or constant folding.
   */
  static boolean preservesTyping(CtVariable<?> variable, CtExpression<?> e) {
    String declared = CertainTypes.declared(variable);
    if (declared == null
        || EXTENDED_EXPONENT.contains(declared)
        || !declared.equals(CertainTypes.exact(e))
        || !CertainTypes.sameExecutable(variable, e)) {
      return false;
    }
    return variable.hasModifier(ModifierKind.FINAL) || definitelyNotConstant(e);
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
          || (element instanceof CtUnaryOperator<?> unary && isIncrementOrDecrement(unary))) {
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

  private static boolean isIncrementOrDecrement(CtUnaryOperator<?> unary) {
    UnaryOperatorKind kind = unary.getKind();
    return kind == UnaryOperatorKind.PREINC
        || kind == UnaryOperatorKind.PREDEC
        || kind == UnaryOperatorKind.POSTINC
        || kind == UnaryOperatorKind.POSTDEC;
  }
}
