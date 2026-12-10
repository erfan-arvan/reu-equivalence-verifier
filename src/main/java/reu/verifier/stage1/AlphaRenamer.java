package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import spoon.reflect.code.CtCatchVariable;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.cu.SourcePosition;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtType;
import spoon.reflect.declaration.CtVariable;
import spoon.reflect.reference.CtCatchVariableReference;
import spoon.reflect.reference.CtLocalVariableReference;
import spoon.reflect.reference.CtParameterReference;
import spoon.reflect.reference.CtVariableReference;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * Normalizer for stage 1: renames every parameter, local variable and catch variable, and every
 * reference to it, to a canonical name given by declaration order ({@code __reu_v0}, {@code
 * __reu_v1}, ...).
 *
 * <p>Soundness: for one program P, the renamed program N(P) behaves exactly like P because (1) each
 * declaration gets a distinct name, so no two variables are merged; (2) the names use a prefix that
 * the stage has checked does not occur in either input, so no field, method or type is captured;
 * (3) every reference is renamed together with the declaration it is bound to; and (4) parameter
 * and local names are not observable under the project's observation model. Fields, methods and
 * types are not renamed. Hence N(P) equal to N(Q) implies P equivalent to Q.
 */
final class AlphaRenamer {

  static final String PREFIX = "__reu_v";

  private AlphaRenamer() {}

  /** A reference could not be bound to a declaration that this renamer knows. */
  static final class UnresolvedBinding extends Exception {
    private static final long serialVersionUID = 1L;

    UnresolvedBinding(String message) {
      super(message);
    }
  }

  /**
   * Renames in place.
   *
   * @return the number of declarations renamed
   */
  static int canonicalize(CtCompilationUnit unit) throws UnresolvedBinding {
    List<CtVariable<?>> declarations = new ArrayList<>();
    List<CtVariableReference<?>> references = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      for (CtVariable<?> variable : type.getElements(new TypeFilter<>(CtVariable.class))) {
        if (isRenamed(variable)) {
          declarations.add(variable);
        }
      }
      for (CtVariableReference<?> reference :
          type.getElements(new TypeFilter<>(CtVariableReference.class))) {
        if (isRenamed(reference)) {
          references.add(reference);
        }
      }
    }

    Map<CtVariable<?>, String> canonicalName = new IdentityHashMap<>();
    for (int i = 0; i < declarations.size(); i++) {
      canonicalName.put(declarations.get(i), PREFIX + i);
    }

    // Resolve every reference before renaming anything: Spoon looks declarations up by name.
    Map<CtVariableReference<?>, String> newReferenceName = new IdentityHashMap<>();
    for (CtVariableReference<?> reference : references) {
      CtVariable<?> declaration = reference.getDeclaration();
      if (declaration == null) {
        throw new UnresolvedBinding(
            "cannot resolve variable '" + reference.getSimpleName() + "'" + at(reference));
      }
      String name = canonicalName.get(declaration);
      if (name == null || !declaration.getSimpleName().equals(reference.getSimpleName())) {
        throw new UnresolvedBinding(
            "variable '"
                + reference.getSimpleName()
                + "'"
                + at(reference)
                + " resolves outside the renamed declarations");
      }
      newReferenceName.put(reference, name);
    }

    canonicalName.forEach(CtVariable::setSimpleName);
    newReferenceName.forEach(CtVariableReference::setSimpleName);
    return declarations.size();
  }

  private static boolean isRenamed(CtVariable<?> variable) {
    return variable instanceof CtParameter<?>
        || variable instanceof CtLocalVariable<?>
        || variable instanceof CtCatchVariable<?>;
  }

  private static boolean isRenamed(CtVariableReference<?> reference) {
    return reference instanceof CtParameterReference<?>
        || reference instanceof CtLocalVariableReference<?>
        || reference instanceof CtCatchVariableReference<?>;
  }

  private static String at(CtElement element) {
    SourcePosition position = element.getPosition();
    if (position == null || !position.isValidPosition()) {
      CtElement parent = element.isParentInitialized() ? element.getParent() : null;
      position = parent == null ? null : parent.getPosition();
    }
    return position != null && position.isValidPosition() ? " at line " + position.getLine() : "";
  }
}
