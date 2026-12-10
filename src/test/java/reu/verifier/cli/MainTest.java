package reu.verifier.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** In-process tests of argument handling and the report format; see CliIT for the packaged jar. */
class MainTest {

  private record Run(int code, String out, String err) {
    JsonNode json() throws Exception {
      return new ObjectMapper().readTree(out);
    }
  }

  private static Run run(String... args) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ByteArrayOutputStream err = new ByteArrayOutputStream();
    int code =
        Main.run(
            args,
            new PrintStream(out, true, StandardCharsets.UTF_8),
            new PrintStream(err, true, StandardCharsets.UTF_8));
    return new Run(
        code, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
  }

  @Test
  void writesOneJsonLineWithTheAgreedFields(@TempDir Path dir) throws Exception {
    Path a = Files.writeString(dir.resolve("A.java"), "class A { int f(int a) { return a; } }");
    Path b = Files.writeString(dir.resolve("B.java"), "class A { int f(int z) { return z; } }");

    Run run =
        run("--original", a.toString(), "--refactored", b.toString(), "--timeout-ms", "60000");

    assertThat(run.code()).isZero();
    assertThat(run.out().strip()).doesNotContain("\n");
    JsonNode json = run.json();
    assertThat(json.get("schemaVersion").asInt()).isEqualTo(ReportJson.SCHEMA_VERSION);
    assertThat(json.get("verdict").asText()).isEqualTo("EQUIVALENT");
    assertThat(json.get("provedBy").asText()).isEqualTo("stage1/alpha-renaming");
    assertThat(json.get("verifierVersion").asText()).isNotBlank();
    JsonNode first = json.get("attempts").get(0);
    assertThat(first.get("stage").asText()).isEqualTo("stage0/exact-text");
    assertThat(first.get("outcome").asText()).isEqualTo("NO_MATCH");
    assertThat(first.has("detail")).isTrue();
    assertThat(first.has("millis")).isTrue();
  }

  @Test
  void unreadableInputIsReportedAsInconclusive(@TempDir Path dir) throws Exception {
    Run run =
        run(
            "--original",
            dir.resolve("missing.java").toString(),
            "--refactored",
            dir.resolve("x").toString());

    assertThat(run.code()).isZero();
    assertThat(run.json().get("verdict").asText()).isEqualTo("INCONCLUSIVE");
    assertThat(run.json().get("provedBy").isNull()).isTrue();
    assertThat(run.json().get("attempts").get(0).get("outcome").asText()).isEqualTo("INPUT_ERROR");
  }

  @Test
  void usageErrorsExitWithCode2AndNoReport() {
    for (String[] args :
        new String[][] {
          {},
          {"--original", "a"},
          {"--original", "a", "--refactored"},
          {"--original", "a", "--refactored", "b", "--timeout-ms", "soon"},
          {"--original", "a", "--refactored", "b", "--timeout-ms", "0"},
          {"--original", "a", "--refactored", "b", "--verbose", "yes"},
        }) {
      Run run = run(args);
      assertThat(run.code()).as(String.join(" ", args)).isEqualTo(Main.EXIT_USAGE);
      assertThat(run.out()).isEmpty();
      assertThat(run.err()).contains("usage:");
    }
  }
}
