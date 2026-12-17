package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import spoon.reflect.declaration.CtCompilationUnit;

/**
 * Searches for steps of the registered rules ({@link RewriteRules}) that turn the original and the
 * refactored program into the same program, up to alpha-renaming. The search knows nothing about
 * individual rules: it only asks each rule for its applicable steps.
 *
 * <p>A state is a pair of step sequences, one per program. A program is never copied: it is rebuilt
 * when needed by parsing its source again and replaying its steps ({@link Certificate#replay}), so
 * every rule always checks its conditions on a freshly built model of the current program.
 *
 * <ol>
 *   <li><b>Normalization.</b> Each program is rewritten with the rules' normalizing steps until
 *       none applies: each time the first step of the first rule (in registry order) that has one.
 *       A repeated program, the step limit or the deadline stops it.
 *   <li><b>Start states.</b> The pair of original programs, and the pairs built from their
 *       normalized versions. A normalized program starts with the cost of its normalizing steps.
 *       Starting from the originals too means that a normalizing step can never cut off a path.
 *   <li><b>Search.</b> Best first: the state with the lowest {@code cost + distance} is expanded,
 *       where {@code cost} is the number of steps on both sides and {@code distance} the number of
 *       lines in which the two programs' printed forms (after alpha-renaming) differ (zero when
 *       unguided). Expanding applies one step of any rule to either program (only the original when
 *       one-sided). States already reached at no higher cost are skipped.
 *   <li><b>Goal.</b> Two programs with the same printed form. The certificate is then replayed from
 *       the source texts and compared structurally ({@link Certificate#check}); only then is it
 *       returned.
 * </ol>
 *
 * <p>The search stops at the goal, when no state is left, at the state limit, or at the deadline.
 * Not finding a common program says nothing about equivalence.
 */
final class CombinedSearch {

  /** What the search may do; the ablation switches. All variants share the same limits. */
  record Config(
      boolean normalize,
      boolean search,
      boolean guided,
      boolean twoSided,
      int maxDepth,
      int maxStates,
      int maxNormalizingSteps) {

    static final String PREFIX = "reu.combined.";

    static Config defaults() {
      return new Config(true, true, true, true, 8, 200, 100);
    }

    /** The defaults, overridden by system properties {@code reu.combined.<name>}. */
    static Config fromSystemProperties() {
      Config d = defaults();
      return new Config(
          flag("normalize", d.normalize()),
          flag("search", d.search()),
          flag("guided", d.guided()),
          flag("twoSided", d.twoSided()),
          number("maxDepth", d.maxDepth()),
          number("maxStates", d.maxStates()),
          number("maxNormalizingSteps", d.maxNormalizingSteps()));
    }

    private static boolean flag(String name, boolean fallback) {
      String value = System.getProperty(PREFIX + name);
      return value == null ? fallback : Boolean.parseBoolean(value.strip());
    }

    private static int number(String name, int fallback) {
      String value = System.getProperty(PREFIX + name);
      if (value == null) {
        return fallback;
      }
      try {
        return Math.max(0, Integer.parseInt(value.strip()));
      } catch (NumberFormatException e) {
        return fallback;
      }
    }
  }

  /** The result of a search. */
  sealed interface Outcome permits Met, NotMet {
    int statesExpanded();
  }

  /** A checked certificate was found. */
  record Met(Certificate certificate, int statesExpanded) implements Outcome {}

  /** No common program was found; {@code reason} says why the search stopped. */
  record NotMet(String reason, int statesExpanded) implements Outcome {}

  private record State(
      List<Certificate.Choice> original,
      List<Certificate.Choice> refactored,
      String originalKey,
      String refactoredKey,
      int cost,
      int priority,
      long order) {}

  private final String originalSource;
  private final String refactoredSource;
  private final Config config;
  private final Deadline deadline;
  private long sequence;

  private CombinedSearch(
      String originalSource, String refactoredSource, Config config, Deadline deadline) {
    this.originalSource = originalSource;
    this.refactoredSource = refactoredSource;
    this.config = config;
    this.deadline = deadline;
  }

  /**
   * Runs the search. Both sources must parse, and their programs must be inside the Stage 1
   * allow-list ({@link ConstructGuard}); the caller checks this.
   */
  static Outcome run(
      String originalSource, String refactoredSource, Config config, Deadline deadline)
      throws DeadlineExceededException {
    return new CombinedSearch(originalSource, refactoredSource, config, deadline).run();
  }

  private Outcome run() throws DeadlineExceededException {
    List<Certificate.Choice> none = List.of();
    List<List<Certificate.Choice>> originalStarts = new ArrayList<>();
    List<List<Certificate.Choice>> refactoredStarts = new ArrayList<>();
    originalStarts.add(none);
    refactoredStarts.add(none);
    if (config.normalize()) {
      List<Certificate.Choice> normalized = normalize(originalSource);
      if (!normalized.isEmpty()) {
        originalStarts.add(normalized);
      }
      if (config.twoSided()) {
        normalized = normalize(refactoredSource);
        if (!normalized.isEmpty()) {
          refactoredStarts.add(normalized);
        }
      }
    }

    PriorityQueue<State> queue =
        new PriorityQueue<>(
            (a, b) ->
                a.priority() != b.priority()
                    ? Integer.compare(a.priority(), b.priority())
                    : Long.compare(a.order(), b.order()));
    Map<String, Integer> bestCost = new HashMap<>();
    for (List<Certificate.Choice> original : originalStarts) {
      String originalKey = key(originalSource, original);
      for (List<Certificate.Choice> refactored : refactoredStarts) {
        Outcome met =
            offer(
                queue,
                bestCost,
                original,
                refactored,
                originalKey,
                key(refactoredSource, refactored),
                original.size() + refactored.size(),
                0);
        if (met != null) {
          return met;
        }
      }
    }
    if (!config.search()) {
      return new NotMet("normalized programs differ; search disabled", 0);
    }

    int expanded = 0;
    State state;
    while ((state = queue.poll()) != null) {
      deadline.check();
      Integer best = bestCost.get(pairKey(state.originalKey(), state.refactoredKey()));
      if (best != null && best < state.cost()) {
        continue; // reached again more cheaply after this entry was queued
      }
      if (state.cost() >= config.maxDepth()) {
        continue;
      }
      if (expanded >= config.maxStates()) {
        return new NotMet("state limit of " + config.maxStates() + " reached", expanded);
      }
      expanded++;
      Outcome met = expand(queue, bestCost, state, true, expanded);
      if (met == null && config.twoSided()) {
        met = expand(queue, bestCost, state, false, expanded);
      }
      if (met != null) {
        return met;
      }
    }
    return new NotMet("no common program within " + config.maxDepth() + " step(s)", expanded);
  }

  /** Adds every one-step successor of {@code state} on one side; returns a goal if one is found. */
  private @Nullable Outcome expand(
      PriorityQueue<State> queue,
      Map<String, Integer> bestCost,
      State state,
      boolean originalSide,
      int expanded)
      throws DeadlineExceededException {
    String source = originalSide ? originalSource : refactoredSource;
    List<Certificate.Choice> path = originalSide ? state.original() : state.refactored();
    CtCompilationUnit current = rebuild(source, path);
    if (current == null) {
      return null;
    }
    for (Certificate.Choice choice : candidates(current)) {
      deadline.check();
      List<Certificate.Choice> extended = new ArrayList<>(path);
      extended.add(choice);
      String childKey = key(source, extended);
      Outcome met =
          originalSide
              ? offer(
                  queue,
                  bestCost,
                  extended,
                  state.refactored(),
                  childKey,
                  state.refactoredKey(),
                  state.cost() + 1,
                  expanded)
              : offer(
                  queue,
                  bestCost,
                  state.original(),
                  extended,
                  state.originalKey(),
                  childKey,
                  state.cost() + 1,
                  expanded);
      if (met != null) {
        return met;
      }
    }
    return null;
  }

  /** Every step of every rule applicable to {@code unit}, as replayable choices. */
  private static List<Certificate.Choice> candidates(CtCompilationUnit unit) {
    List<Certificate.Choice> choices = new ArrayList<>();
    for (RewriteRule rule : RewriteRules.all()) {
      List<RewriteStep> steps = rule.steps(unit);
      for (int i = 0; i < steps.size(); i++) {
        choices.add(
            new Certificate.Choice(
                rule.id(), Certificate.Kind.STEP, i, steps.get(i).description()));
      }
      if (rule.hasSeparateNormalizingSteps()) {
        steps = rule.normalizingSteps(unit);
        for (int i = 0; i < steps.size(); i++) {
          choices.add(
              new Certificate.Choice(
                  rule.id(), Certificate.Kind.NORMALIZE, i, steps.get(i).description()));
        }
      }
    }
    return choices;
  }

  /** Queues a state unless it was reached at no higher cost; returns a goal if it is one. */
  private @Nullable Outcome offer(
      PriorityQueue<State> queue,
      Map<String, Integer> bestCost,
      List<Certificate.Choice> original,
      List<Certificate.Choice> refactored,
      String originalKey,
      String refactoredKey,
      int cost,
      int expanded) {
    if (originalKey.equals(refactoredKey) && (!original.isEmpty() || !refactored.isEmpty())) {
      Certificate certificate = new Certificate(original, refactored);
      if (Certificate.check(originalSource, refactoredSource, certificate) == null) {
        return new Met(certificate, expanded);
      }
    }
    String pair = pairKey(originalKey, refactoredKey);
    Integer best = bestCost.get(pair);
    if (best != null && best <= cost) {
      return null;
    }
    bestCost.put(pair, cost);
    int priority = cost + (config.guided() ? distance(originalKey, refactoredKey) : 0);
    queue.add(
        new State(original, refactored, originalKey, refactoredKey, cost, priority, sequence++));
    return null;
  }

  /** Applies normalizing steps to one program until none applies or a limit is reached. */
  private List<Certificate.Choice> normalize(String source) throws DeadlineExceededException {
    List<Certificate.Choice> choices = new ArrayList<>();
    CtCompilationUnit unit = rebuild(source, choices);
    if (unit == null) {
      return choices;
    }
    Set<String> seen = new HashSet<>();
    seen.add(Certificate.print(unit));
    while (choices.size() < config.maxNormalizingSteps()) {
      deadline.check();
      Certificate.Choice applied = null;
      for (RewriteRule rule : RewriteRules.all()) {
        List<RewriteStep> steps = rule.normalizingSteps(unit);
        if (!steps.isEmpty()) {
          RewriteStep step = steps.get(0);
          step.apply();
          Certificate.Kind kind =
              rule.hasSeparateNormalizingSteps()
                  ? Certificate.Kind.NORMALIZE
                  : Certificate.Kind.STEP;
          applied = new Certificate.Choice(rule.id(), kind, 0, step.description());
          break;
        }
      }
      if (applied == null) {
        break;
      }
      choices.add(applied);
      if (!seen.add(Certificate.print(unit))) {
        break; // a cycle: stop with what is applied so far, which is still sound
      }
    }
    return choices;
  }

  /** The program after {@code path}, or null if it cannot be rebuilt. */
  private static @Nullable CtCompilationUnit rebuild(String source, List<Certificate.Choice> path) {
    try {
      return Certificate.replay(source, path);
    } catch (SpoonParser.ParseFailure | Certificate.ReplayFailure e) {
      return null;
    }
  }

  /**
   * The printed form of the program after {@code path}, with parameters and locals renamed by
   * declaration order, so that programs equal up to renaming get the same key.
   */
  private static String key(String source, List<Certificate.Choice> path) {
    CtCompilationUnit unit = rebuild(source, path);
    if (unit == null) {
      return "\u0000unbuildable";
    }
    try {
      AlphaRenamer.canonicalize(unit);
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return "\u0000unresolved\n" + Certificate.print(unit);
    }
    return Certificate.print(unit);
  }

  private static String pairKey(String originalKey, String refactoredKey) {
    return originalKey + "\u0000\u0000" + refactoredKey;
  }

  /** The number of lines in one printed form but not the other, counting repeats. */
  static int distance(String left, String right) {
    Map<String, Integer> count = new HashMap<>();
    for (String line : left.split("\n")) {
      count.merge(line.strip(), 1, Integer::sum);
    }
    for (String line : right.split("\n")) {
      count.merge(line.strip(), -1, Integer::sum);
    }
    int total = 0;
    for (int value : count.values()) {
      total += Math.abs(value);
    }
    return total;
  }
}
