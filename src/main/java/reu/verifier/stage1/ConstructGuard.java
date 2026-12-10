package reu.verifier.stage1;

import java.util.Optional;
import org.checkerframework.checker.nullness.qual.Nullable;
import spoon.reflect.code.CtLambda;
import spoon.reflect.code.CtNewClass;
import spoon.reflect.code.CtRecordPattern;
import spoon.reflect.code.CtTypePattern;
import spoon.reflect.cu.SourcePosition;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtRecord;
import spoon.reflect.declaration.CtType;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * Stage 1's allow-list. Alpha-renaming relies on Spoon mapping each variable reference to its
 * declaration by lexical lookup. That lookup is simple and reliable for parameters, local, loop and
 * catch variables in ordinary method bodies. It is not relied on yet for constructs that add their
 * own scoping rules, so these stop the stage until each has its own soundness argument and tests:
 *
 * <ul>
 *   <li>lambdas (their parameters live in a nested scope),
 *   <li>anonymous and local classes (they capture enclosing variables),
 *   <li>records (component names are tied to implicit constructor parameters and accessors),
 *   <li>type and record patterns (pattern variables have flow-sensitive scope).
 * </ul>
 */
final class ConstructGuard {

  private ConstructGuard() {}

  /** Describes the first unsupported construct, or empty if the unit is inside the allow-list. */
  static Optional<String> firstUnsupported(CtCompilationUnit unit) {
    for (CtType<?> type : unit.getDeclaredTypes()) {
      Optional<String> found = firstUnsupported(type);
      if (found.isPresent()) {
        return found;
      }
    }
    return Optional.empty();
  }

  private static Optional<String> firstUnsupported(CtType<?> root) {
    for (CtElement element : root.getElements(new TypeFilter<>(CtElement.class))) {
      String what = describe(element);
      if (what != null) {
        return Optional.of(what + at(element));
      }
    }
    return Optional.empty();
  }

  private static @Nullable String describe(CtElement element) {
    if (element instanceof CtLambda<?>) {
      return "lambda";
    }
    if (element instanceof CtNewClass<?> newClass && newClass.getAnonymousClass() != null) {
      return "anonymous class";
    }
    if (element instanceof CtRecord) {
      return "record";
    }
    if (element instanceof CtType<?> type && type.isLocalType()) {
      return "local class";
    }
    if (element instanceof CtTypePattern || element instanceof CtRecordPattern) {
      return "pattern variable";
    }
    return null;
  }

  private static String at(CtElement element) {
    SourcePosition position = element.getPosition();
    return position != null && position.isValidPosition() ? " at line " + position.getLine() : "";
  }
}
