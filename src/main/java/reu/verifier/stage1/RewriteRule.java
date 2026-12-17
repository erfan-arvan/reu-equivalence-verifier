package reu.verifier.stage1;

import java.util.List;
import spoon.reflect.declaration.CtCompilationUnit;

/**
 * A behavior-preserving transformation, offered to the combined search ({@link CombinedSearch}) one
 * step at a time. Every step a rule returns must preserve behavior on the program it was found in,
 * under conditions the rule checks on that program as it is now (not on facts remembered from an
 * earlier version). The search relies on nothing else: it contains no rule-specific logic.
 *
 * <p>To add a transformation, implement this interface and add it to {@link RewriteRules#all()}.
 */
interface RewriteRule {

  /** A short stable name, used in reports and certificates. */
  String id();

  /**
   * Every applicable step, in a deterministic order (the same program gives the same list). The
   * position of a step in this list identifies it in a certificate.
   */
  List<RewriteStep> steps(CtCompilationUnit unit);

  /**
   * The steps in the rule's normalizing direction (inlined, merged, sorted), applied first and
   * without search. By default the same as {@link #steps}; a rule whose single steps have no
   * direction (such as swapping two statements) gives a different list here.
   */
  default List<RewriteStep> normalizingSteps(CtCompilationUnit unit) {
    return steps(unit);
  }

  /** True if {@link #normalizingSteps} differs from {@link #steps}. */
  default boolean hasSeparateNormalizingSteps() {
    return false;
  }
}
