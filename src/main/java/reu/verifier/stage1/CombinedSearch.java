package reu.verifier.stage1;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * <p>A program reached on one side is identified by the steps from that side's source. A program is
 * never copied: it is rebuilt when needed by parsing its source again and replaying its steps
 * ({@link Certificate#replay}), so every rule always checks its conditions on a freshly built model
 * of the current program. Its <em>key</em> is its printed form after alpha-renaming, so programs
 * equal up to renaming have the same key.
 *
 * <ol>
 *   <li><b>Normalization.</b> Each program is rewritten with the rules' normalizing steps until
 *       none applies: each time the first step of the first rule that has one. This is done for up
 *       to {@link Config#orders} rule orders (rotations of the registry order), because a fixed
 *       order can carry a program past the point where it meets the other side. A repeated program,
 *       the step limit or the deadline stops it.
 *   <li><b>Meeting during normalization.</b> The start programs of a side are its source (step 0)
 *       and every program normalization passed (with {@link Config#intermediates}; otherwise only
 *       each end). With {@link Config#tables}, any key shared by the two sides is a meeting; the
 *       meetings with the fewest steps are tried first.
 *   <li><b>Search.</b> Best first over pairs of programs, one per side, starting from every pair of
 *       start programs: the pair with the lowest {@code cost + distance} is expanded, where {@code
 *       cost} is the number of steps on both sides and {@code distance} the number of lines in
 *       which the two keys differ (zero when unguided). Expanding applies one step of any rule to
 *       either program (only the original when one-sided). Pairs already reached at no higher cost
 *       are skipped.
 *   <li><b>Meeting during the search.</b> With {@link Config#tables}, every program the search
 *       creates is recorded in its side's table (seeded with the start programs) and looked up in
 *       the other side's table. So the two sides meet as soon as each has reached a common program,
 *       in whatever pairs, not only when both programs of one pair are equal. The search itself is
 *       unchanged, so it finds every meeting it found without the tables, at the same state or
 *       earlier. Each side's path is at most {@code maxDepth} steps.
 *   <li><b>Goal.</b> A meeting is only a candidate. Its certificate is replayed from the source
 *       texts and compared structurally ({@link Certificate#check}); only then is it returned. A
 *       key match alone proves nothing.
 * </ol>
 *
 * <p>The search stops at the goal, when no state is left, at the state limit, or at the deadline.
 * Not finding a common program says nothing about equivalence.
 */
final class CombinedSearch {

  /** Keys of programs that cannot be compared start with this character. */
  private static final String NOT_COMPARABLE = "\u0000";

  /** What the search may do; the ablation switches. All variants share the same limits. */
  record Config(
      boolean normalize,
      boolean search,
      boolean guided,
      boolean twoSided,
      int maxDepth,
      int maxStates,
      int maxNormalizingSteps,
      boolean intermediates,
      boolean tables,
      int orders) {

    static final String PREFIX = "reu.combined.";

    /** Rule orders tried by default during normalization. */
    static final int DEFAULT_ORDERS = 3;

    /** The earlier switches; meeting tables and rule orders take their defaults. */
    Config(
        boolean normalize,
        boolean search,
        boolean guided,
        boolean twoSided,
        int maxDepth,
        int maxStates,
        int maxNormalizingSteps) {
      this(
          normalize,
          search,
          guided,
          twoSided,
          maxDepth,
          maxStates,
          maxNormalizingSteps,
          true,
          true,
          DEFAULT_ORDERS);
    }

    static Config defaults() {
      return new Config(true, true, true, true, 8, 200, 100, true, true, DEFAULT_ORDERS);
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
          number("maxNormalizingSteps", d.maxNormalizingSteps()),
          flag("intermediates", d.intermediates()),
          flag("tables", d.tables()),
          number("orders", d.orders()));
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

  /** A program reached on one side: the steps from that side's source, and its key. */
  private record Reached(List<Certificate.Choice> path, String key) {}

  /** A state of the search over pairs ({@code tables} off). */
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
    List<Reached> originals = starts(originalSource, true);
    List<Reached> refactoreds = starts(refactoredSource, config.twoSided());
    return search(originals, refactoreds);
  }

  // ---------------------------------------------------------------------------------------------
  // Start programs: the original, and what normalization reaches

  /**
   * The programs a side starts from: its source (no steps), and, if {@code normalized}, the
   * programs normalization reaches under each rule order (all of them with {@code intermediates},
   * otherwise only each end). Each path appears once, in order of discovery.
   */
  private List<Reached> starts(String source, boolean normalized) throws DeadlineExceededException {
    Map<List<Certificate.Choice>, Reached> found = new LinkedHashMap<>();
    List<Certificate.Choice> none = List.of();
    found.put(none, new Reached(none, key(source, none)));
    if (!normalized || !config.normalize()) {
      return new ArrayList<>(found.values());
    }
    List<RewriteRule> registry = RewriteRules.all();
    int orders = Math.min(Math.max(1, config.orders()), registry.size());
    for (int rotation = 0; rotation < orders; rotation++) {
      List<Certificate.Choice> path = normalize(source, rotated(registry, rotation));
      int first = config.intermediates() ? 1 : path.size();
      for (int length = Math.max(1, first); length <= path.size(); length++) {
        deadline.check();
        List<Certificate.Choice> prefix = List.copyOf(path.subList(0, length));
        if (!found.containsKey(prefix)) {
          found.put(prefix, new Reached(prefix, key(source, prefix)));
        }
      }
    }
    return new ArrayList<>(found.values());
  }

  /** The registry order rotated left by {@code rotation} places. */
  private static List<RewriteRule> rotated(List<RewriteRule> registry, int rotation) {
    List<RewriteRule> order = new ArrayList<>(registry.subList(rotation, registry.size()));
    order.addAll(registry.subList(0, rotation));
    return order;
  }

  /** Applies normalizing steps to one program until none applies or a limit is reached. */
  private List<Certificate.Choice> normalize(String source, List<RewriteRule> order)
      throws DeadlineExceededException {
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
      for (RewriteRule rule : order) {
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

  // ---------------------------------------------------------------------------------------------
  // Search

  /** The shortest known path to each key, one table per side ({@code tables}). */
  private final Map<String, List<Certificate.Choice>> originalTable = new HashMap<>();

  private final Map<String, List<Certificate.Choice>> refactoredTable = new HashMap<>();

  private Outcome search(List<Reached> originals, List<Reached> refactoreds)
      throws DeadlineExceededException {
    // Meetings among the start programs: every program normalization passed, on either side.
    if (config.tables()) {
      for (Reached reached : originals) {
        recordIfShorter(originalTable, reached);
      }
      for (Reached reached : refactoreds) {
        recordIfShorter(refactoredTable, reached);
      }
      List<Certificate> meetings = new ArrayList<>();
      for (Map.Entry<String, List<Certificate.Choice>> entry : originalTable.entrySet()) {
        List<Certificate.Choice> other = refactoredTable.get(entry.getKey());
        if (other != null && comparable(entry.getKey())) {
          Certificate candidate = new Certificate(entry.getValue(), other);
          if (candidate.size() > 0) {
            meetings.add(candidate);
          }
        }
      }
      meetings.sort(Comparator.comparingInt(Certificate::size).thenComparing(Object::toString));
      for (Certificate candidate : meetings) {
        deadline.check();
        if (Certificate.check(originalSource, refactoredSource, candidate) == null) {
          return new Met(candidate, 0);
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
    for (Reached original : originals) {
      for (Reached refactored : refactoreds) {
        deadline.check();
        Outcome met =
            offer(
                queue,
                bestCost,
                original.path(),
                refactored.path(),
                original.key(),
                refactored.key(),
                original.path().size() + refactored.path().size(),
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

  /**
   * Adds every one-step successor of {@code state} on one side; returns a goal if one is found.
   * With {@code tables}, each new program is first recorded in its side's table and looked up in
   * the other side's, so a program met in any earlier state of the other side is found here.
   */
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
      if (config.tables()) {
        Outcome met = meet(new Reached(List.copyOf(extended), childKey), originalSide, expanded);
        if (met != null) {
          return met;
        }
      }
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

  /**
   * Records a program reached on one side and looks its key up in the other side's table. A hit is
   * only a candidate: its certificate must pass {@link Certificate#check}.
   */
  private @Nullable Outcome meet(Reached child, boolean originalSide, int expanded) {
    Map<String, List<Certificate.Choice>> own = originalSide ? originalTable : refactoredTable;
    Map<String, List<Certificate.Choice>> other = originalSide ? refactoredTable : originalTable;
    if (!recordIfShorter(own, child) || !comparable(child.key())) {
      return null;
    }
    List<Certificate.Choice> met = other.get(child.key());
    if (met == null) {
      return null;
    }
    Certificate candidate =
        originalSide ? new Certificate(child.path(), met) : new Certificate(met, child.path());
    if (Certificate.check(originalSource, refactoredSource, candidate) == null) {
      return new Met(candidate, expanded);
    }
    return null;
  }

  /** Records {@code reached} unless its key was reached with no more steps; true if recorded. */
  private static boolean recordIfShorter(
      Map<String, List<Certificate.Choice>> table, Reached reached) {
    List<Certificate.Choice> known = table.get(reached.key());
    if (known != null && known.size() <= reached.path().size()) {
      return false;
    }
    table.put(reached.key(), reached.path());
    return true;
  }

  private static boolean comparable(String key) {
    return !key.startsWith(NOT_COMPARABLE);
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
    if (originalKey.equals(refactoredKey)
        && comparable(originalKey)
        && (!original.isEmpty() || !refactored.isEmpty())) {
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

  private static String pairKey(String originalKey, String refactoredKey) {
    return originalKey + "\u0000\u0000" + refactoredKey;
  }

  // ---------------------------------------------------------------------------------------------
  // Shared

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
      return NOT_COMPARABLE + "unbuildable";
    }
    try {
      AlphaRenamer.canonicalize(unit);
    } catch (AlphaRenamer.UnresolvedBinding e) {
      return NOT_COMPARABLE + "unresolved\n" + Certificate.print(unit);
    }
    return Certificate.print(unit);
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
