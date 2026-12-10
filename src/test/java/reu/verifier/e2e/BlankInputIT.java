package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.Processes;
import reu.verifier.testsupport.PythonAdapter;

/** Two identical blank files are rejected by the packaged jar and by the Python adapter. */
class BlankInputIT {

  @ParameterizedTest
  @ValueSource(strings = {"", "  \n\t\n"})
  void jarReportsAnInputError(String blank, @TempDir Path dir) throws Exception {
    Path a = Files.writeString(dir.resolve("A.java"), blank);
    Path b = Files.writeString(dir.resolve("B.java"), blank);
    Processes.Result result =
        Processes.run(
            List.of(
                "java",
                "-jar",
                E2eEnvironment.verifierJar().toString(),
                "--original",
                a.toString(),
                "--refactored",
                b.toString()),
            dir,
            Map.of(),
            Duration.ofMinutes(2));
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    JsonNode report = new ObjectMapper().readTree(result.stdout().strip());
    assertThat(report.get("verdict").asText()).isEqualTo("INCONCLUSIVE");
    assertThat(report.get("attempts")).hasSize(1);
    assertThat(report.get("attempts").get(0).get("stage").asText()).isEqualTo("runner");
    assertThat(report.get("attempts").get(0).get("outcome").asText()).isEqualTo("INPUT_ERROR");
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "  \n\t\n"})
  void adapterReturnsInconclusive(String blank, @TempDir Path dir) throws Exception {
    Path a = Files.writeString(dir.resolve("A.java"), blank);
    Path b = Files.writeString(dir.resolve("B.java"), blank);
    assertThat(PythonAdapter.call(E2eEnvironment.moduleDir(), a, b, 60).result())
        .isEqualTo("INCONCLUSIVE");
  }
}
