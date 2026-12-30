package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Meeting points in the combined stage: intermediate programs of normalization, the tables that
 * find meetings across different search states, several rule orders in normalization, and the
 * name-independent order of Slide Statements. Each test turns one feature on and off.
 */
class SearchTablesTest {

  private static final String MEMBERS =
      "int calls; int k0; int k1; int next() { calls++; return calls; }"
          + " void log() { calls += 10; }";

  private static final Path CORPUS = Path.of("src/test/resources/corpus");

  private static String wrap(String body) {
    return "class A { " + MEMBERS + " " + body + " }";
  }

  /** A configuration with every limit at its default. */
  private static CombinedSearch.Config config(
      boolean normalize, boolean search, boolean intermediates, boolean tables, int orders) {
    return config(normalize, search, intermediates, tables, orders, 200, 100);
  }

  private static CombinedSearch.Config config(
      boolean normalize,
      boolean search,
      boolean intermediates,
      boolean tables,
      int orders,
      int maxStates,
      int maxNormalizingSteps) {
    return new CombinedSearch.Config(
        normalize,
        search,
        true,
        true,
        8,
        maxStates,
        maxNormalizingSteps,
        intermediates,
        tables,
        orders);
  }

  private static StageResult check(String original, String refactored, CombinedSearch.Config c)
      throws Exception {
    return checkSources(wrap(original), wrap(refactored), c);
  }

  private static StageResult checkSources(
      String original, String refactored, CombinedSearch.Config c) throws Exception {
    return CombinedCheck.run(
        VerificationRequest.ofSources(original, refactored),
        Deadline.after(Duration.ofSeconds(60)),
        c);
  }

  private static CombinedSearch.Outcome search(
      String original, String refactored, CombinedSearch.Config c) throws Exception {
    return CombinedSearch.run(original, refactored, c, Deadline.after(Duration.ofSeconds(60)));
  }

  private static void assertProved(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Proved.class);
  }

  private static void assertNotProved(StageResult result) {
    assertThat(result).isNotInstanceOf(StageResult.Proved.class);
  }

  /** Three temporaries; normalization inlines one per step. */
  private static final String THREE_TEMPS =
      "int f(int a) { int t = a + 1; int u = t * 2; int w = u - 3; return w; }";

  /** {@link #THREE_TEMPS} after one step, with other names. */
  private static final String AFTER_ONE_STEP =
      "int f(int b) { int x = (b + 1) * 2; int y = x - 3; return y; }";

  @Nested
  class Intermediates {

    /** Two normalizing steps: the sides end at different programs but pass a common one. */
    private CombinedSearch.Config limited(boolean intermediates) {
      return config(true, false, intermediates, true, 1, 200, 2);
    }

    @Test
    void aProgramPassedOnTheWayIsAMeeting() throws Exception {
      assertProved(check(THREE_TEMPS, AFTER_ONE_STEP, limited(true)));
      assertProved(check(AFTER_ONE_STEP, THREE_TEMPS, limited(true)));
    }

    @Test
    void comparingOnlyTheEndsMissesIt() throws Exception {
      assertNotProved(check(THREE_TEMPS, AFTER_ONE_STEP, limited(false)));
      assertNotProved(check(AFTER_ONE_STEP, THREE_TEMPS, limited(false)));
    }

    @Test
    void theShortestMeetingIsReturned() throws Exception {
      CombinedSearch.Outcome outcome =
          search(wrap(THREE_TEMPS), wrap(AFTER_ONE_STEP), limited(true));
      assertThat(outcome).isInstanceOf(CombinedSearch.Met.class);
      Certificate certificate = ((CombinedSearch.Met) outcome).certificate();
      assertThat(certificate.original()).hasSize(1);
      assertThat(certificate.refactored()).isEmpty();
    }
  }

  @Nested
  class RuleOrders {

    /**
     * With Inline Temp first, {@code t} is inlined. With Slide Statements first, {@code t} is moved
     * before {@code u}, away from its use, and is not inlined: the two orders end at different
     * programs, and the refactored program is the second one.
     */
    private static final String ORIGINAL =
        "int f(int a, int b) { int u = b + 1; int t = a * 2; k0 = t; k1 = u; return 0; }";

    private static final String SLID =
        "int f(int a, int b) { int t = a * 2; int u = b + 1; k0 = t; k1 = u; return 0; }";

    @ParameterizedTest(name = "orders = {0}")
    @ValueSource(ints = {2, 3, 4, 10})
    void anotherOrderReachesTheMeeting(int orders) throws Exception {
      assertProved(check(ORIGINAL, SLID, config(true, false, true, true, orders)));
      assertProved(check(SLID, ORIGINAL, config(true, false, true, true, orders)));
    }

    @ParameterizedTest(name = "orders = {0}")
    @ValueSource(ints = {0, 1})
    void theRegistryOrderAloneMissesIt(int orders) throws Exception {
      assertNotProved(check(ORIGINAL, SLID, config(true, false, true, true, orders)));
      assertNotProved(check(SLID, ORIGINAL, config(true, false, true, true, orders)));
    }
  }

  @Nested
  class Tables {

    /** Each side needs steps that the other side's pairs do not reach together soon. */
    private static final String ORIGINAL =
        "int f(int a, int b) { int t = a + 1; log(); k0 = t; int s = b + 1; log(); k1 = s;"
            + " return 0; }";

    private static final String REFACTORED =
        "int f(int a, int b) { log(); int q = a + 1; k0 = q; log(); k1 = b + 1; return 0; }";

    @Test
    void aMeetingAcrossDifferentStatesIsFoundSooner() throws Exception {
      assertProved(check(ORIGINAL, REFACTORED, config(false, true, false, true, 1, 4, 100)));
      assertNotProved(check(ORIGINAL, REFACTORED, config(false, true, false, false, 1, 4, 100)));
    }

    static Stream<Path> equivalentCorpus() throws IOException {
      try (Stream<Path> cases = Files.list(CORPUS.resolve("equivalent"))) {
        return cases.sorted().toList().stream();
      }
    }

    /** The search is the same with and without tables, so the tables can only find more. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("equivalentCorpus")
    void neverNeedMoreStatesThanThePairSearch(Path pair) throws Exception {
      String original = Files.readString(pair.resolve("Original.java"));
      String refactored = Files.readString(pair.resolve("Refactored.java"));
      for (boolean normalize : new boolean[] {false, true}) {
        CombinedSearch.Outcome without =
            search(original, refactored, config(normalize, true, false, false, 1));
        CombinedSearch.Outcome with =
            search(original, refactored, config(normalize, true, false, true, 1));
        if (without instanceof CombinedSearch.Met) {
          assertThat(with).isInstanceOf(CombinedSearch.Met.class);
          assertThat(with.statesExpanded()).isLessThanOrEqualTo(without.statesExpanded());
        }
      }
    }
  }

  @Nested
  class NameIndependentSlide {

    private final SlideStatementsStage stage = new SlideStatementsStage();

    private StageResult slide(String original, String refactored) throws Exception {
      return stage.attempt(
          VerificationRequest.ofSources(wrap(original), wrap(refactored)),
          Deadline.after(Duration.ofSeconds(60)));
    }

    /** Normalization only: the two normalized programs must be equal up to renaming. */
    private final CombinedSearch.Config normalizationOnly = config(true, false, false, true, 1);

    /**
     * The refactored program reorders the declarations and renames them. Sorting by the printed
     * names put them in different orders on the two sides, so normalization ended at different
     * programs (checked against the earlier sort key).
     */
    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiter = '#',
        value = {
          "int f(int a, int b) { int x = a; int y = b; log(); return x - y; }"
              + " # int f(int a, int b) { int p = b; int q = a; log(); return q - p; }"
              + " # declarations slide past a call",
          "int f(int a, int b) { int x = a * 2; int y = b * 3; int z = a + b; log();"
              + " return x + y + z; }"
              + " # int f(int a, int b) { int c = a + b; int d = b * 3; int e = a * 2; log();"
              + " return e + d + c; }"
              + " # three declarations in reverse order and renamed",
        })
    void sortsProgramsEqualUpToRenamingTheSameWay(String original, String refactored, String why)
        throws Exception {
      assertThat(check(original, refactored, normalizationOnly))
          .as(why)
          .isInstanceOf(StageResult.Proved.class);
      assertThat(check(refactored, original, normalizationOnly))
          .as(why)
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    @Tag("soundness")
    void stillDeclinesASwapThatChangesTheResult() throws Exception {
      String original = "int f(int a, int b) { int x = a; int y = b; return x - y; }";
      String swapped = "int f(int a, int b) { int p = b; int q = a; return p - q; }";
      assertNotProved(check(original, swapped, CombinedSearch.Config.defaults()));
      assertNotProved(check(swapped, original, CombinedSearch.Config.defaults()));
      assertThat(slide(original, swapped)).isInstanceOf(StageResult.Inconclusive.class);
    }

    @Test
    void theOrderIsStableWhenOnlyNamesDiffer() throws Exception {
      // Both statements read the same parameter; only the declared names tell them apart.
      String program = "int f(int a) { int x = a; int y = a; return x - y; }";
      assertThat(slide(program, program)).isInstanceOf(StageResult.Inconclusive.class);
    }
  }

  @Nested
  @Tag("soundness")
  class Soundness {

    static Stream<Path> nonEquivalentCorpus() throws IOException {
      try (Stream<Path> cases = Files.list(CORPUS.resolve("non-equivalent"))) {
        return cases.sorted().toList().stream();
      }
    }

    private static List<CombinedSearch.Config> variants() {
      return List.of(
          CombinedSearch.Config.defaults(),
          config(true, false, true, true, 4),
          config(false, true, false, true, 1),
          config(true, true, true, false, 4));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nonEquivalentCorpus")
    void noVariantProvesANonEquivalentPair(Path pair) throws Exception {
      String original = Files.readString(pair.resolve("Original.java"));
      String refactored = Files.readString(pair.resolve("Refactored.java"));
      for (CombinedSearch.Config variant : variants()) {
        assertNotProved(checkSources(original, refactored, variant));
        assertNotProved(checkSources(refactored, original, variant));
      }
    }

    @Test
    void everyMeetingIsReplayedBeforeItIsReturned() throws Exception {
      String original = wrap(THREE_TEMPS);
      String refactored = wrap(AFTER_ONE_STEP);
      CombinedSearch.Outcome outcome =
          search(original, refactored, config(true, false, true, true, 1, 200, 2));
      assertThat(outcome).isInstanceOf(CombinedSearch.Met.class);
      assertThat(
              Certificate.check(original, refactored, ((CombinedSearch.Met) outcome).certificate()))
          .isNull();
    }

    @Test
    void aSharedKeyDoesNotProveAChangedProgram() throws Exception {
      // The same shape after inlining, but a different constant: no meeting may be accepted.
      assertNotProved(
          check(
              THREE_TEMPS,
              "int f(int b) { int x = (b + 1) * 2; int y = x - 4; return y; }",
              CombinedSearch.Config.defaults()));
    }
  }

  @Nested
  class Configuration {

    @Test
    void defaultsTurnEverythingOn() {
      CombinedSearch.Config defaults = CombinedSearch.Config.defaults();
      assertThat(defaults.intermediates()).isTrue();
      assertThat(defaults.tables()).isTrue();
      assertThat(defaults.orders()).isEqualTo(CombinedSearch.Config.DEFAULT_ORDERS);
    }

    @Test
    void systemPropertiesSwitchTheNewFeatures() {
      String prefix = CombinedSearch.Config.PREFIX;
      System.setProperty(prefix + "intermediates", "false");
      System.setProperty(prefix + "tables", "false");
      System.setProperty(prefix + "orders", "1");
      try {
        CombinedSearch.Config config = CombinedSearch.Config.fromSystemProperties();
        assertThat(config.intermediates()).isFalse();
        assertThat(config.tables()).isFalse();
        assertThat(config.orders()).isEqualTo(1);
      } finally {
        System.clearProperty(prefix + "intermediates");
        System.clearProperty(prefix + "tables");
        System.clearProperty(prefix + "orders");
      }
    }

    @Test
    void theEarlierConstructorKeepsTheNewDefaults() {
      CombinedSearch.Config config = new CombinedSearch.Config(true, true, true, true, 8, 200, 100);
      assertThat(config.intermediates()).isTrue();
      assertThat(config.tables()).isTrue();
      assertThat(config.orders()).isEqualTo(CombinedSearch.Config.DEFAULT_ORDERS);
    }
  }
}
