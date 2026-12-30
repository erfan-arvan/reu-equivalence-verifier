package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.code.CtBlock;
import spoon.reflect.code.CtCFlowBreak;
import spoon.reflect.code.CtInvocation;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.code.CtStatement;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.reflect.declaration.CtElement;
import spoon.reflect.declaration.CtExecutable;
import spoon.reflect.declaration.CtParameter;
import spoon.reflect.declaration.CtType;
import spoon.reflect.reference.CtCatchVariableReference;
import spoon.reflect.reference.CtLocalVariableReference;
import spoon.reflect.reference.CtParameterReference;
import spoon.reflect.reference.CtVariableReference;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * The Slide Statements normalizer: the statements of every block are put into one canonical order,
 * moving a statement only past statements it is independent of.
 *
 * <p>Each move swaps two adjacent statements {@code A; B} into {@code B; A}, an instance of the
 * KeY/REFINITY model {@code SlideStatements/Correct} (closed automatically). The model requires
 * that neither statement writes a location the other reads or writes, that at most one of them can
 * complete abruptly, and that if one completes abruptly the other writes nothing that is observed
 * afterwards. Two statements are independent here in exactly two cases:
 *
 * <ul>
 *   <li>Both are local ({@link LocalEffects}): they touch only primitive locals and parameters, so
 *       their read and write sets are known exactly, they cannot throw, and they make no call. They
 *       are independent if neither writes a name the other reads or writes. A declaration counts as
 *       a write of its name, so a declaration never moves past a use of its variable.
 *   <li>One is a local declaration whose initializer writes nothing ({@code int t = a + 1;}), and
 *       the other is any statement that does not mention the declared name and assigns, increments
 *       or declares none of the names the initializer reads. A local is written only through its
 *       name (lambdas and local classes are excluded), so the other statement cannot touch the
 *       declared variable or change what the initializer reads, and the declaration cannot throw,
 *       call or write anything else. If the other statement completes abruptly, the declared
 *       variable is dead: it is in scope only in the rest of this block, and no {@code catch} or
 *       {@code finally} block can see it.
 * </ul>
 *
 * <p>The canonical order is the topological order of the dependence graph (an edge from each
 * statement to every later statement it is not independent of) that always takes the available
 * statement with the smallest sort key: its printed form with parameters named by position and
 * other locals by order of occurrence, so that the choice does not depend on their names. Every
 * topological order of that graph is reachable from the original order by swapping adjacent
 * independent statements, so the rewrite preserves behavior; and two orders that differ by such
 * swaps have the same graph, so they get the same canonical order. The sequence of external calls
 * is unchanged, since a statement that moves past another never calls.
 */
final class SlideStatements {

  private static final NormalFormCheck.Rule RULE =
      new NormalFormCheck.Rule() {
        @Override
        public int normalize(CtCompilationUnit unit, Deadline deadline)
            throws DeadlineExceededException {
          return normalizeAll(unit, deadline);
        }

        @Override
        public String nothingApplied() {
          return "no statements could be reordered";
        }

        @Override
        public String differenceContext(int stepsOriginal, int stepsRefactored) {
          return "after reordering "
              + stepsOriginal
              + " + "
              + stepsRefactored
              + " block(s) into canonical order";
        }

        @Override
        public String provedDetail(int stepsOriginal, int stepsRefactored) {
          return "equal after putting independent statements in canonical order in "
              + stepsOriginal
              + " block(s) of the original and "
              + stepsRefactored
              + " of the refactored program";
        }
      };

  private SlideStatements() {}

  static StageResult check(VerificationRequest request, Deadline deadline)
      throws DeadlineExceededException {
    return NormalFormCheck.run(request, deadline, RULE);
  }

  /**
   * Puts the statements of every block into canonical order.
   *
   * @return the number of blocks whose order changed
   */
  static int normalizeAll(CtCompilationUnit unit, Deadline deadline)
      throws DeadlineExceededException {
    // A compilation unit's declared types are a derived property, which Spoon's scanner does not
    // descend into; scan each type.
    List<CtBlock<?>> blocks = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      blocks.addAll(type.getElements(new TypeFilter<>(CtBlock.class)));
    }
    int changed = 0;
    for (CtBlock<?> block : blocks) {
      deadline.check();
      if (canonicalize(block)) {
        changed++;
      }
    }
    return changed;
  }

  private static List<CtBlock<?>> blocks(CtCompilationUnit unit) {
    // A compilation unit's declared types are a derived property, which Spoon's scanner does not
    // descend into; scan each type.
    List<CtBlock<?>> blocks = new ArrayList<>();
    for (CtType<?> type : unit.getDeclaredTypes()) {
      blocks.addAll(type.getElements(new TypeFilter<>(CtBlock.class)));
    }
    return blocks;
  }

  /**
   * The rule for the combined search. A single step swaps two adjacent independent statements,
   * which has no direction; the normalizing step puts one whole block into canonical order (a
   * sequence of such swaps).
   */
  static final RewriteRule REWRITE_RULE =
      new RewriteRule() {
        @Override
        public String id() {
          return "slide-statements";
        }

        @Override
        public List<RewriteStep> steps(CtCompilationUnit unit) {
          List<RewriteStep> steps = new ArrayList<>();
          for (CtBlock<?> block : blocks(unit)) {
            List<CtStatement> statements = block.getStatements();
            for (int i = 0; i + 1 < statements.size(); i++) {
              int at = i;
              CtStatement first = statements.get(i);
              CtStatement second = statements.get(i + 1);
              if (independent(Node.of(first), Node.of(second))) {
                steps.add(
                    new RewriteStep(
                        "swap statements " + i + " and " + (i + 1) + Positions.at(first),
                        () -> {
                          List<CtStatement> swapped = new ArrayList<>(block.getStatements());
                          swapped.set(at, second);
                          swapped.set(at + 1, first);
                          block.setStatements(swapped);
                        }));
              }
            }
          }
          return steps;
        }

        @Override
        public List<RewriteStep> normalizingSteps(CtCompilationUnit unit) {
          List<RewriteStep> steps = new ArrayList<>();
          for (CtBlock<?> block : blocks(unit)) {
            List<CtStatement> order = canonicalOrder(block);
            if (order != null) {
              steps.add(
                  new RewriteStep(
                      "put the block" + Positions.at(block) + " in canonical order",
                      () -> block.setStatements(order)));
            }
          }
          return steps;
        }

        @Override
        public boolean hasSeparateNormalizingSteps() {
          return true;
        }
      };

  /** One statement of a block, with what the independence check needs. */
  private record Node(
      CtStatement statement,
      LocalEffects.@Nullable Effects effects,
      Set<String> mentioned,
      Set<String> written,
      String key) {

    static Node of(CtStatement statement) {
      return new Node(
          statement,
          LocalEffects.ofStatement(statement),
          LocalEffects.mentionedNames(statement),
          LocalEffects.writtenNames(statement),
          printedKey(statement));
    }
  }

  private static boolean canonicalize(CtBlock<?> block) {
    List<CtStatement> order = canonicalOrder(block);
    if (order == null) {
      return false;
    }
    block.setStatements(order);
    return true;
  }

  /** The block's statements in canonical order, or null if that is their current order. */
  private static @Nullable List<CtStatement> canonicalOrder(CtBlock<?> block) {
    List<CtStatement> statements = new ArrayList<>(block.getStatements());
    if (statements.size() < 2) {
      return null;
    }
    List<Node> nodes = new ArrayList<>();
    for (CtStatement statement : statements) {
      nodes.add(Node.of(statement));
    }
    // predecessors.get(j): the earlier statements that must stay before statement j.
    List<List<Node>> predecessors = new ArrayList<>();
    for (int j = 0; j < nodes.size(); j++) {
      List<Node> mustPrecede = new ArrayList<>();
      for (Node earlier : nodes.subList(0, j)) {
        if (!independent(earlier, nodes.get(j))) {
          mustPrecede.add(earlier);
        }
      }
      predecessors.add(mustPrecede);
    }

    List<CtStatement> order = new ArrayList<>();
    Set<Node> placed = Collections.newSetFromMap(new IdentityHashMap<>());
    while (order.size() < nodes.size()) {
      Node chosen = null;
      for (int j = 0; j < nodes.size(); j++) {
        Node candidate = nodes.get(j);
        if (placed.contains(candidate) || !placed.containsAll(predecessors.get(j))) {
          continue;
        }
        if (chosen == null || candidate.key().compareTo(chosen.key()) < 0) {
          chosen = candidate;
        }
      }
      if (chosen == null) {
        throw new IllegalStateException("dependence graph has a cycle");
      }
      placed.add(chosen);
      order.add(chosen.statement());
    }
    return order.equals(statements) ? null : order;
  }

  /** True if the two statements may be swapped when adjacent (see the class comment). */
  private static boolean independent(Node first, Node second) {
    if (isBarrier(first.statement()) || isBarrier(second.statement())) {
      return false;
    }
    LocalEffects.Effects a = first.effects();
    LocalEffects.Effects b = second.effects();
    if (a != null && b != null) {
      return a.commutesWith(b);
    }
    if (a != null) {
      return declarationCommutesWith(a, second);
    }
    if (b != null) {
      return declarationCommutesWith(b, first);
    }
    return false;
  }

  /**
   * Jumps and explicit constructor calls stay where they are: nothing moves past them. Moving a
   * declaration past a jump would only add dead code, and a constructor call must come first.
   */
  private static boolean isBarrier(CtStatement statement) {
    return statement instanceof CtCFlowBreak
        || (statement instanceof CtInvocation<?> invocation
            && invocation.getExecutable().isConstructor());
  }

  /**
   * True if {@code declaration} is a local declaration whose initializer writes nothing, and {@code
   * other} neither mentions the declared name nor writes a name the initializer reads.
   */
  private static boolean declarationCommutesWith(LocalEffects.Effects declaration, Node other) {
    String declared = declaration.declared();
    return declared != null
        && declaration.writes().equals(Set.of(declared))
        && !other.mentioned().contains(declared)
        && LocalEffects.disjoint(declaration.reads(), other.written());
  }

  /**
   * The statement's sort key: its printed form without comments, which do not affect behavior, with
   * parameters named by their position ({@code p0}, {@code p1}, ...) and the other locals in order
   * of first occurrence in the statement ({@code v0}, {@code v1}, ...), followed by its printed
   * form with the real names, which only breaks ties. So the canonical order does not depend on the
   * names of locals unless two statements differ in nothing else, and two programs equal up to
   * renaming are sorted the same way in every other case. These names do not change when statements
   * move. Any order this key picks is valid; the key only chooses which.
   */
  private static String printedKey(CtStatement statement) {
    CtStatement copy = statement.clone();
    List<CtElement> originals = statement.getElements(new TypeFilter<>(CtElement.class));
    List<CtElement> copies = copy.getElements(new TypeFilter<>(CtElement.class));
    if (originals.size() != copies.size()) {
      throw new IllegalStateException("a clone has a different shape");
    }
    for (CtElement element : copies) {
      element.setComments(new ArrayList<>());
    }
    String named = copy.toString();
    Map<String, String> renamed = new HashMap<>();
    for (int i = 0; i < copies.size(); i++) {
      CtElement element = copies.get(i);
      CtElement original = originals.get(i);
      if (original instanceof CtParameterReference<?> parameter) {
        ((CtVariableReference<?>) element).setSimpleName(positional(parameter));
      } else if (original instanceof CtLocalVariable<?> local) {
        ((CtLocalVariable<?>) element).setSimpleName(placeholder(renamed, local.getSimpleName()));
      } else if (original instanceof CtLocalVariableReference<?>
          || original instanceof CtCatchVariableReference<?>) {
        CtVariableReference<?> reference = (CtVariableReference<?>) element;
        reference.setSimpleName(placeholder(renamed, reference.getSimpleName()));
      }
    }
    return copy + "\u0000" + named;
  }

  /** {@code p} and the parameter's position, or its name if the position is unknown. */
  private static String positional(CtParameterReference<?> reference) {
    CtParameter<?> parameter = reference.getDeclaration();
    CtExecutable<?> executable = parameter == null ? null : parameter.getParent();
    if (executable != null) {
      int index = executable.getParameters().indexOf(parameter);
      if (index >= 0) {
        return "p" + index;
      }
    }
    return "?" + reference.getSimpleName();
  }

  private static String placeholder(Map<String, String> renamed, String name) {
    return renamed.computeIfAbsent(name, n -> "v" + renamed.size());
  }
}
