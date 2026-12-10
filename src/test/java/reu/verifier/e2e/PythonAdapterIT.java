package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.testsupport.CorpusCase;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.PythonAdapter;
import reu.verifier.testsupport.PythonAdapter.Call;

/**
 * The pipeline interface, exercised the way the pipeline uses it: {@code from main import
 * checkEquivalence}, three positional arguments, a 2-tuple back. Every failure mode must come back
 * as {@code ("INCONCLUSIVE", reason)} without raising.
 */
class PythonAdapterIT {

  private static final Path MODULE = E2eEnvironment.moduleDir();

  private static CorpusCase corpusCase(String label, String name) throws Exception {
    return CorpusCase.load(label).stream()
        .filter(c -> c.name().equals(name))
        .findFirst()
        .orElseThrow();
  }

  private static Call call(CorpusCase c, Object budget, Map<String, String> env) throws Exception {
    return PythonAdapter.call(
        MODULE, c.original(), c.refactored(), budget, env, Duration.ofMinutes(2));
  }

  private static Path script(Path dir, String name, String body) throws Exception {
    Path file = dir.resolve(name);
    Files.writeString(file, "#!/bin/sh\n" + body + "\n");
    Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
    return file;
  }

  @Test
  void stage0ProofComesBackAsEquivalent() throws Exception {
    Call call = call(corpusCase(CorpusCase.EQUIVALENT, "identical-text"), 60, Map.of());
    assertThat(call.result()).isEqualTo("EQUIVALENT");
    assertThat(call.reason()).startsWith("stage0/exact-text").contains("[verifier 0.1.0");
  }

  @Test
  void stage1ProofComesBackAsEquivalent() throws Exception {
    Call call = call(corpusCase(CorpusCase.EQUIVALENT, "rename-locals"), 60, Map.of());
    assertThat(call.result()).isEqualTo("EQUIVALENT");
    assertThat(call.reason()).startsWith("stage1/alpha-renaming");
  }

  @Test
  void nonEquivalentPairComesBackInconclusiveWithEveryStageExplained() throws Exception {
    Call call = call(corpusCase(CorpusCase.NON_EQUIVALENT, "swapped-uses"), 60, Map.of());
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason())
        .contains("stage0/exact-text: NO_MATCH")
        .contains("stage1/alpha-renaming: NO_MATCH");
  }

  @Test
  void integerAndFloatBudgetsAreAccepted() throws Exception {
    CorpusCase c = corpusCase(CorpusCase.EQUIVALENT, "identical-text");
    assertThat(call(c, 30, Map.of()).result()).isEqualTo("EQUIVALENT");
    assertThat(call(c, 30.5, Map.of()).result()).isEqualTo("EQUIVALENT");
    assertThat(call(c, "30", Map.of()).result()).isEqualTo("EQUIVALENT");
  }

  @Test
  void invalidBudgetIsInconclusive() throws Exception {
    CorpusCase c = corpusCase(CorpusCase.EQUIVALENT, "identical-text");
    for (Object budget : new Object[] {0, -1, "soon", null}) {
      Call call = call(c, budget, Map.of());
      assertThat(call.result()).as(String.valueOf(budget)).isEqualTo("INCONCLUSIVE");
      assertThat(call.reason()).contains("invalid time budget");
    }
  }

  @Test
  void missingJarIsInconclusive(@TempDir Path dir) throws Exception {
    Call call =
        call(
            corpusCase(CorpusCase.EQUIVALENT, "identical-text"),
            60,
            Map.of("REU_VERIFIER_JAR", dir.resolve("absent.jar").toString()));
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason()).contains("jar not found");
  }

  @Test
  void missingJavaIsInconclusive(@TempDir Path dir) throws Exception {
    Call call =
        call(
            corpusCase(CorpusCase.EQUIVALENT, "identical-text"),
            60,
            Map.of("REU_VERIFIER_JAVA", dir.resolve("no-such-java").toString()));
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason()).contains("cannot run java");
  }

  @Test
  void crashingVerifierIsInconclusive(@TempDir Path dir) throws Exception {
    Path crashing = script(dir, "java", "echo 'Exception in thread main' >&2; exit 1");
    Call call =
        call(
            corpusCase(CorpusCase.EQUIVALENT, "identical-text"),
            60,
            Map.of("REU_VERIFIER_JAVA", crashing.toString()));
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason()).contains("exited with code 1");
  }

  @Test
  void unreadableOrForgedOutputIsInconclusive(@TempDir Path dir) throws Exception {
    CorpusCase c = corpusCase(CorpusCase.EQUIVALENT, "identical-text");
    String[] outputs = {
      "echo not-json",
      "echo",
      // A claim of equivalence under an unknown schema must not be trusted.
      "echo '{\"schemaVersion\": 99, \"verdict\": \"EQUIVALENT\", \"provedBy\": \"x\"}'",
      // EQUIVALENT without a proving stage is malformed.
      "echo '{\"schemaVersion\": 1, \"verdict\": \"EQUIVALENT\", \"provedBy\": null, \"attempts\": []}'",
    };
    for (int i = 0; i < outputs.length; i++) {
      Path fake = script(dir, "java" + i, outputs[i]);
      Call call = call(c, 60, Map.of("REU_VERIFIER_JAVA", fake.toString()));
      assertThat(call.result()).as(outputs[i]).isEqualTo("INCONCLUSIVE");
    }
  }

  @Test
  void hungVerifierIsStoppedAfterBudgetPlusGrace(@TempDir Path dir) throws Exception {
    Path hanging = script(dir, "java", "exec sleep 120");
    Call call =
        call(
            corpusCase(CorpusCase.EQUIVALENT, "identical-text"),
            1,
            Map.of("REU_VERIFIER_JAVA", hanging.toString()));
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason()).contains("exceeded");
    // 1 s budget + 5 s grace, plus Python start-up.
    assertThat(call.elapsed()).isLessThan(Duration.ofSeconds(20));
  }
}
