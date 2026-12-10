package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.testsupport.CorpusCase;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.Processes;

/** The packaged jar, run as the adapter runs it: a separate JVM, one JSON line on stdout. */
class CliIT {

  private static Processes.Result runJar(Path workDir, String... args) throws Exception {
    List<String> command =
        new ArrayList<>(List.of("java", "-jar", E2eEnvironment.verifierJar().toString()));
    command.addAll(List.of(args));
    return Processes.run(command, workDir, Map.of(), Duration.ofMinutes(2));
  }

  private static JsonNode verify(Path workDir, CorpusCase c) throws Exception {
    Processes.Result result =
        runJar(
            workDir,
            "--original",
            c.original().toString(),
            "--refactored",
            c.refactored().toString());
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    String stdout = result.stdout().strip();
    assertThat(stdout).as("stdout must be exactly one JSON line").doesNotContain("\n");
    return new ObjectMapper().readTree(stdout);
  }

  @Test
  void everyCorpusCaseGetsItsExpectedVerdictFromTheJar(@TempDir Path dir) throws Exception {
    for (CorpusCase c : CorpusCase.all()) {
      JsonNode report = verify(dir, c);
      assertThat(report.get("verdict").asText())
          .as(c.toString())
          .isEqualTo(c.expectedVerdict().name());
      if (c.expectedProvedBy().isPresent()) {
        assertThat(report.get("provedBy").asText())
            .as(c.toString())
            .isEqualTo(c.expectedProvedBy().get());
      } else {
        assertThat(report.get("provedBy").isNull()).as(c.toString()).isTrue();
      }
    }
  }

  @Test
  void reportCarriesSchemaAndVersion(@TempDir Path dir) throws Exception {
    JsonNode report = verify(dir, CorpusCase.load(CorpusCase.EQUIVALENT).get(0));
    assertThat(report.get("schemaVersion").asInt()).isEqualTo(1);
    assertThat(report.get("verifierVersion").asText()).startsWith("0.1.0");
  }

  @Test
  void missingInputIsAReportNotACrash(@TempDir Path dir) throws Exception {
    Processes.Result result =
        runJar(
            dir,
            "--original",
            dir.resolve("nope.java").toString(),
            "--refactored",
            dir.resolve("x.java").toString());
    assertThat(result.exitCode()).isZero();
    JsonNode report = new ObjectMapper().readTree(result.stdout());
    assertThat(report.get("verdict").asText()).isEqualTo("INCONCLUSIVE");
    assertThat(report.get("attempts").get(0).get("outcome").asText()).isEqualTo("INPUT_ERROR");
  }

  @Test
  void usageErrorExitsWith2(@TempDir Path dir) throws Exception {
    Processes.Result result = runJar(dir, "--original");
    assertThat(result.exitCode()).isEqualTo(2);
    assertThat(result.stdout()).isEmpty();
  }

  @Test
  void stdoutStaysCleanEvenWhenSpoonHasThingsToSay(@TempDir Path dir) throws Exception {
    Path a = Files.writeString(dir.resolve("A.java"), "class A { int f() { return missing(); } }");
    Path b = Files.writeString(dir.resolve("B.java"), "class A { int f() { return missing( ; } }");
    Processes.Result result = runJar(dir, "--original", a.toString(), "--refactored", b.toString());
    assertThat(result.exitCode()).isZero();
    assertThat(result.stdout().strip().lines().count()).isEqualTo(1);
    assertThat(new ObjectMapper().readTree(result.stdout()).get("verdict").asText())
        .isEqualTo("INCONCLUSIVE");
  }
}
