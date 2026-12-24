package reu.verifier.stage1;

import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;
import spoon.reflect.code.BinaryOperatorKind;
import spoon.reflect.code.CtAssignment;
import spoon.reflect.code.CtBinaryOperator;
import spoon.reflect.code.CtCatchVariable;
import spoon.reflect.code.CtConditional;
import spoon.reflect.code.CtConstructorCall;
import spoon.reflect.code.CtExpression;
import spoon.reflect.code.CtFieldAccess;
import spoon.reflect.code.CtFieldRead;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLiteral;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtNewArray;
import spoon.reflect.code.CtNewClass;
import spoon.reflect.code.CtThisAccess;
import spoon.reflect.code.CtTypeAccess;
import spoon.reflect.code.CtUnaryOperator;
import spoon.reflect.code.CtVariableAccess;
import spoon.reflect.code.CtVariableRead;
import spoon.reflect.code.UnaryOperatorKind;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtField;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.reference.CtIntersectionTypeReference;
import spoon.reflect.reference.CtTypeReference;
import spoon.reflect.reference.CtWildcardReference;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The static type of an expression, where it is certain without a class path.
 *
 * <p>In noclasspath mode Spoon reports a type for expressions it cannot resolve, guessed from the
 * context: {@code int a = unknownCall();} reports {@code int} although the method may return {@code
 * Integer} or {@code short}. Rules that depend on a type therefore use this class, which answers
 * only for a small grammar whose typing does not depend on unseen code, and returns {@code null}
 * ("unknown") for everything else:
 *
 * <ul>
 *   <li>literals of primitive type;
 *   <li>reads of parameters and local variables declared with an explicit primitive type;
 *   <li>reads of a primitive field declared in the class that contains the read, through the
 *       implicit or plain {@code this} (a field declared in a class hides any inherited field of
 *       the same name, so unresolved supertypes cannot change the binding);
 *   <li>unary, binary and conditional operators, and assignments and increments of such locals,
 *       typed by the JLS promotion rules from certain operand types;
 *   <li>calls, through the implicit or plain {@code this}, to a non-generic, fixed-arity method
 *       declared in the class that contains the call, whose parameter types are exactly the certain
 *       argument types and whose return type is primitive. Such a method is applicable in the
 *       first, strict phase of overload resolution and is at least as specific as any other
 *       applicable method, including methods of unresolved supertypes (JLS 15.12.2), so the call's
 *       type cannot change when the rest of the program becomes visible.
 * </ul>
 *
 * <p>{@link #of} and {@link #localType} answer only primitive types; type names are the primitive
 * keywords. {@link #exact} and {@link #declared} also answer reference types, for a smaller grammar
 * (see there); a reference type is named by Spoon's printed form of its reference.
 */
final class CertainTypes {

  private static final List<String> NUMERIC =
      List.of("byte", "short", "char", "int", "long", "float", "double");
  private static final List<String> INTEGRAL = List.of("byte", "short", "char", "int", "long");

  private CertainTypes() {}

  /** The certain primitive type of {@code expression}, or {@code null} if it is not certain. */
  static @Nullable String of(CtExpression<?> expression) {
    if (!expression.getTypeCasts().isEmpty()) {
      return null;
    }
    if (expression instanceof CtLiteral<?> literal) {
      return literalType(literal.getValue());
    }
    if (expression instanceof CtFieldRead<?> read) {
      return fieldRead(read);
    }
    if (expression instanceof CtVariableRead<?> read) {
      return localType(read.getVariable().getDeclaration());
    }
    if (expression instanceof CtUnaryOperator<?> unary) {
      return unary(unary);
    }
    if (expression instanceof CtBinaryOperator<?> binary) {
      return binary(binary);
    }
    if (expression instanceof CtConditional<?> conditional) {
      String then = of(conditional.getThenExpression());
      String otherwise = of(conditional.getElseExpression());
      return then != null && then.equals(otherwise) ? then : null;
    }
    if (expression instanceof CtAssignment<?, ?> assignment) {
      // Covers compound assignment too: the type is that of the assigned variable.
      CtExpression<?> assigned = assignment.getAssigned();
      if (assigned instanceof CtVariableAccess<?> access
          && !(assigned instanceof CtFieldAccess<?>)) {
        return localType(access.getVariable().getDeclaration());
      }
      return null;
    }
    if (expression instanceof CtInvocation<?> invocation) {
      return invocation(invocation);
    }
    return null;
  }

  /**
   * The certain static type of {@code expression}, primitive or reference, or {@code null}.
   *
   * <p>Primitive types are those of {@link #of}. A reference type is answered only where the
   * expression fixes it by itself, so that it is not a poly expression (JLS 15.2) and does not
   * depend on unseen code:
   *
   * <ul>
   *   <li>a string literal: {@code java.lang.String};
   *   <li>a read of a local variable or parameter of the same executable, declared with an explicit
   *       type ({@link #declared}): the read has the declared type (after capture conversion, which
   *       is the identity for the types {@code declared} accepts);
   *   <li>{@code new C<A>(...)} with explicit type arguments (not {@code <>}) and no class body:
   *       the type is the class type written (JLS 15.9.1);
   *   <li>an array creation, including an array initializer: the array type.
   * </ul>
   *
   * <p>Everything else is unknown, in particular calls, field reads, conditionals and casts of
   * reference type, the {@code null} literal (its type is the null type) and diamond creations.
   */
  static @Nullable String exact(CtExpression<?> expression) {
    String primitive = of(expression);
    if (primitive != null) {
      return primitive;
    }
    if (!expression.getTypeCasts().isEmpty()) {
      return null;
    }
    if (expression instanceof CtLiteral<?> literal) {
      return literal.getValue() instanceof String ? "java.lang.String" : null;
    }
    if (expression instanceof CtVariableRead<?> read && !(read instanceof CtFieldRead<?>)) {
      CtVariable<?> declaration = read.getVariable().getDeclaration();
      if (declaration == null || !sameExecutable(declaration, expression)) {
        return null;
      }
      return declared(declaration);
    }
    if (expression instanceof CtConstructorCall<?> creation
        && !(expression instanceof CtNewClass<?>)) {
      CtTypeReference<?> type = creation.getType();
      if (type == null || isDiamond(type)) {
        return null;
      }
      return referenceName(type);
    }
    if (expression instanceof CtNewArray<?> array) {
      CtTypeReference<?> type = array.getType();
      return type == null ? null : referenceName(type);
    }
    return null;
  }

  /**
   * The type a local variable or parameter is declared with, primitive or reference, if it is
   * written explicitly (not {@code var}, not varargs, not a catch parameter) and contains no
   * wildcard or intersection; otherwise {@code null}. Wildcards are excluded so that reads of the
   * variable involve no capture conversion.
   */
  static @Nullable String declared(@Nullable CtVariable<?> declaration) {
    CtTypeReference<?> type;
    if (declaration instanceof CtLocalVariable<?> local && !local.isInferred()) {
      type = local.getType();
    } else if (declaration instanceof CtParameter<?> parameter && !parameter.isVarArgs()) {
      type = parameter.getType();
    } else {
      return null;
    }
    if (type == null) {
      return null;
    }
    String primitive = primitive(type);
    if (primitive != null) {
      return primitive;
    }
    return type.isPrimitive() ? null : referenceName(type);
  }

  /** True if {@code a} and {@code b} belong to the same method, constructor or initializer. */
  static boolean sameExecutable(CtElement a, CtElement b) {
    CtElement left = a instanceof CtExecutable<?> ? a : a.getParent(CtExecutable.class);
    CtElement right = b instanceof CtExecutable<?> ? b : b.getParent(CtExecutable.class);
    return left != null && left == right;
  }

  /** The printed name of a reference type, or {@code null} if it has a wildcard or intersection. */
  private static @Nullable String referenceName(CtTypeReference<?> type) {
    if (type instanceof CtWildcardReference
        || type instanceof CtIntersectionTypeReference<?>
        || !type.getElements(new TypeFilter<>(CtWildcardReference.class)).isEmpty()
        || !type.getElements(new TypeFilter<>(CtIntersectionTypeReference.class)).isEmpty()) {
      return null;
    }
    return type.toString();
  }

  /** {@code new C<>(...)}: Spoon marks the inferred type arguments implicit. */
  private static boolean isDiamond(CtTypeReference<?> type) {
    for (CtTypeReference<?> argument : type.getActualTypeArguments()) {
      if (argument.isImplicit()) {
        return true;
      }
    }
    return false;
  }

  /** The declared type of a local variable or parameter, if explicit and primitive. */
  static @Nullable String localType(@Nullable CtVariable<?> declaration) {
    if (declaration instanceof CtLocalVariable<?> local) {
      return local.isInferred() ? null : primitive(local.getType());
    }
    if (declaration instanceof CtParameter<?> parameter) {
      return parameter.isVarArgs() ? null : primitive(parameter.getType());
    }
    if (declaration instanceof CtCatchVariable<?>) {
      return null;
    }
    return null;
  }

  private static @Nullable String literalType(@Nullable Object value) {
    if (value instanceof Integer) {
      return "int";
    }
    if (value instanceof Long) {
      return "long";
    }
    if (value instanceof Boolean) {
      return "boolean";
    }
    if (value instanceof Character) {
      return "char";
    }
    if (value instanceof Double) {
      return "double";
    }
    if (value instanceof Float) {
      return "float";
    }
    return null;
  }

  private static @Nullable String primitive(@Nullable CtTypeReference<?> type) {
    if (type == null || !type.isPrimitive()) {
      return null;
    }
    String name = type.getSimpleName();
    return NUMERIC.contains(name) || name.equals("boolean") ? name : null;
  }

  private static @Nullable String fieldRead(CtFieldRead<?> read) {
    CtField<?> field = read.getVariable().getFieldDeclaration();
    if (field == null || field.isShadow()) {
      return null;
    }
    if (!isOwnThis(read.getTarget(), read) && !isImplicitTypeAccess(read.getTarget())) {
      return null;
    }
    if (read.getParent(CtType.class) != field.getDeclaringType()) {
      return null;
    }
    return primitive(field.getType());
  }

  private static @Nullable String invocation(CtInvocation<?> invocation) {
    CtExecutable<?> declaration = invocation.getExecutable().getExecutableDeclaration();
    if (!(declaration instanceof CtMethod<?> method) || method.isShadow()) {
      return null;
    }
    if (!method.getFormalCtTypeParameters().isEmpty()) {
      return null;
    }
    if (!isOwnThis(invocation.getTarget(), invocation)
        && !isImplicitTypeAccess(invocation.getTarget())) {
      return null;
    }
    if (invocation.getParent(CtType.class) != method.getDeclaringType()) {
      return null;
    }
    List<CtParameter<?>> parameters = method.getParameters();
    List<CtExpression<?>> arguments = invocation.getArguments();
    if (parameters.size() != arguments.size()) {
      return null;
    }
    for (int i = 0; i < parameters.size(); i++) {
      CtParameter<?> parameter = parameters.get(i);
      if (parameter.isVarArgs()) {
        return null;
      }
      String parameterType = primitive(parameter.getType());
      if (parameterType == null || !parameterType.equals(of(arguments.get(i)))) {
        return null;
      }
    }
    return primitive(method.getType());
  }

  /** The target is the implicit {@code this}, or a plain {@code this} of the enclosing class. */
  private static boolean isOwnThis(@Nullable CtExpression<?> target, CtExpression<?> site) {
    if (!(target instanceof CtThisAccess<?> self)) {
      return false;
    }
    if (self.isImplicit()) {
      return true;
    }
    CtType<?> enclosing = site.getParent(CtType.class);
    CtTypeReference<?> type = self.getType();
    return enclosing != null
        && type != null
        && type.getQualifiedName().equals(enclosing.getQualifiedName());
  }

  /** A static member named without a qualifier. */
  private static boolean isImplicitTypeAccess(@Nullable CtExpression<?> target) {
    return target instanceof CtTypeAccess<?> access && access.isImplicit();
  }

  private static @Nullable String unary(CtUnaryOperator<?> unary) {
    UnaryOperatorKind kind = unary.getKind();
    CtExpression<?> operand = unary.getOperand();
    switch (kind) {
      case NOT -> {
        return "boolean".equals(of(operand)) ? "boolean" : null;
      }
      case NEG, POS -> {
        String type = of(operand);
        return type != null && NUMERIC.contains(type) ? unaryPromotion(type) : null;
      }
      case COMPL -> {
        String type = of(operand);
        return type != null && INTEGRAL.contains(type) ? unaryPromotion(type) : null;
      }
      case PREINC, PREDEC, POSTINC, POSTDEC -> {
        if (operand instanceof CtVariableAccess<?> access
            && !(operand instanceof CtFieldAccess<?>)) {
          String type = localType(access.getVariable().getDeclaration());
          return type != null && NUMERIC.contains(type) ? type : null;
        }
        return null;
      }
      default -> {
        return null;
      }
    }
  }

  private static @Nullable String binary(CtBinaryOperator<?> binary) {
    String left = of(binary.getLeftHandOperand());
    String right = of(binary.getRightHandOperand());
    if (left == null || right == null) {
      return null;
    }
    BinaryOperatorKind kind = binary.getKind();
    boolean numeric = NUMERIC.contains(left) && NUMERIC.contains(right);
    boolean integral = INTEGRAL.contains(left) && INTEGRAL.contains(right);
    boolean logical = left.equals("boolean") && right.equals("boolean");
    switch (kind) {
      case PLUS, MINUS, MUL, DIV, MOD -> {
        return numeric ? binaryPromotion(left, right) : null;
      }
      case BITAND, BITOR, BITXOR -> {
        if (logical) {
          return "boolean";
        }
        return integral ? binaryPromotion(left, right) : null;
      }
      case SL, SR, USR -> {
        return integral ? unaryPromotion(left) : null;
      }
      case LT, GT, LE, GE -> {
        return numeric ? "boolean" : null;
      }
      case EQ, NE -> {
        return numeric || logical ? "boolean" : null;
      }
      case AND, OR -> {
        return logical ? "boolean" : null;
      }
      default -> {
        return null;
      }
    }
  }

  /** JLS 5.6: unary numeric promotion. */
  private static String unaryPromotion(String type) {
    return switch (type) {
      case "byte", "short", "char" -> "int";
      default -> type;
    };
  }

  /** JLS 5.6: binary numeric promotion. */
  private static String binaryPromotion(String left, String right) {
    for (String wide : List.of("double", "float", "long")) {
      if (left.equals(wide) || right.equals(wide)) {
        return wide;
      }
    }
    return "int";
  }
}
