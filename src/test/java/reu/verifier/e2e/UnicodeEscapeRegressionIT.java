package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URL;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.Processes;
import reu.verifier.testsupport.PythonAdapter;

/** The escaped-CR regression pair, through the packaged jar and the Python adapter. */
@Tag("soundness")
class UnicodeEscapeRegressionIT {

  private static Path fixture(String file) throws Exception {
    URL url =
        UnicodeEscapeRegressionIT.class
            .getClassLoader()
            .getResource("regression/unicode-cr-escape-before-line-terminator/" + file);
    if (url == null) {
      throw new IllegalStateException("missing test resource " + file);
    }
    return Path.of(url.toURI());
  }

  @Test
  void jarReportsInconclusive(@TempDir Path dir) throws Exception {
    Processes.Result result =
        Processes.run(
            List.of(
                "java",
                "-jar",
                E2eEnvironment.verifierJar().toString(),
                "--original",
                fixture("Original.java").toString(),
                "--refactored",
                fixture("Refactored.java").toString()),
            dir,
            Map.of(),
            Duration.ofMinutes(2));
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    JsonNode report = new ObjectMapper().readTree(result.stdout().strip());
    assertThat(report.get("verdict").asText()).isEqualTo("INCONCLUSIVE");
    assertThat(report.get("attempts").get(0).get("stage").asText()).isEqualTo("stage0/exact-text");
    assertThat(report.get("attempts").get(0).get("outcome").asText()).isEqualTo("NO_MATCH");
  }

  @Test
  void adapterReturnsInconclusive() throws Exception {
    assertThat(
            PythonAdapter.call(
                    E2eEnvironment.moduleDir(),
                    fixture("Original.java"),
                    fixture("Refactored.java"),
                    60)
                .result())
        .isEqualTo("INCONCLUSIVE");
  }
}
