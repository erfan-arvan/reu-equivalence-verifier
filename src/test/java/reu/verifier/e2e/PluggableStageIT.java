package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.FakeStage2;
import reu.verifier.testsupport.PythonAdapter;
import reu.verifier.testsupport.PythonAdapter.Call;
import reu.verifier.testsupport.StubbornStage;

/**
 * End to end, a new stage plugs in without touching the runner, the CLI or the Python adapter: the
 * test ships the fake Stage 2 the way a real one would be shipped (its class plus a {@code
 * META-INF/services} line in the jar) and calls the unchanged {@code main.py}.
 */
class PluggableStageIT {

  private static final Path MODULE = E2eEnvironment.moduleDir();

  /** Beyond Stages 0 and 1: the bodies really differ (x + x vs 2 * x). */
  private static Path[] pairBeyondStage1(Path dir) throws Exception {
    return new Path[] {
      Files.writeString(dir.resolve("Original.java"), "class A { int f(int x) { return x + x; } }"),
      Files.writeString(
          dir.resolve("Refactored.java"), "class A { int f(int x) { return 2 * x; } }"),
    };
  }

  @Test
  void withoutTheFakeStageThePairIsInconclusive(@TempDir Path dir) throws Exception {
    Path[] pair = pairBeyondStage1(dir);
    Call call = PythonAdapter.call(MODULE, pair[0], pair[1], 60);
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
  }

  @Test
  void fakeStage2ShippedInTheJarIsUsedByTheUnchangedAdapter(@TempDir Path dir) throws Exception {
    Path jar =
        E2eEnvironment.jarWithExtraStages(
            E2eEnvironment.verifierJar(),
            dir.resolve("with-stage2.jar"),
            List.of(FakeStage2.class));
    Path[] pair = pairBeyondStage1(dir);

    Call call =
        PythonAdapter.call(
            MODULE,
            pair[0],
            pair[1],
            60,
            Map.of("REU_VERIFIER_JAR", jar.toString()),
            Duration.ofMinutes(2));

    assertThat(call.result()).isEqualTo("EQUIVALENT");
    assertThat(call.reason()).startsWith(FakeStage2.ID);
  }

  @Test
  void stage0StillWinsWhenItCanProve(@TempDir Path dir) throws Exception {
    Path jar =
        E2eEnvironment.jarWithExtraStages(
            E2eEnvironment.verifierJar(),
            dir.resolve("with-stage2.jar"),
            List.of(FakeStage2.class));
    Path same = Files.writeString(dir.resolve("Same.java"), "class A { int f() { return 1; } }");

    Call call =
        PythonAdapter.call(
            MODULE,
            same,
            same,
            60,
            Map.of("REU_VERIFIER_JAR", jar.toString()),
            Duration.ofMinutes(2));

    assertThat(call.result()).isEqualTo("EQUIVALENT");
    assertThat(call.reason()).startsWith("stage0/exact-text");
  }

  @Test
  void aPluggedStageThatIgnoresTheDeadlineIsCutOffByTheRunner(@TempDir Path dir) throws Exception {
    Path jar =
        E2eEnvironment.jarWithExtraStages(
            E2eEnvironment.verifierJar(),
            dir.resolve("with-stubborn.jar"),
            List.of(StubbornStage.class));
    Path[] pair = pairBeyondStage1(dir);

    Call call =
        PythonAdapter.call(
            MODULE,
            pair[0],
            pair[1],
            3,
            Map.of("REU_VERIFIER_JAR", jar.toString()),
            Duration.ofMinutes(1));

    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    // Reported by the Java runner (not the adapter's hard kill), within the budget plus start-up.
    assertThat(call.reason()).contains(StubbornStage.ID + ": TIMEOUT");
    assertThat(call.elapsed()).isLessThan(Duration.ofSeconds(8));
  }
}
