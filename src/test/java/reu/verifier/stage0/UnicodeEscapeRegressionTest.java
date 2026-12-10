package reu.verifier.stage0;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.api.Deadline;
import reu.verifier.api.VerificationRequest;
import reu.verifier.runner.Attempt;
import reu.verifier.runner.StageRunner;
import reu.verifier.runner.Verdict;
import reu.verifier.runner.VerificationReport;
import reu.verifier.testsupport.WitnessRunner;

/**
 * Regression for a false {@code EQUIVALENT} from Stage 0. In {@code Original.java} the text block
 * has an escaped carriage return followed by a raw CR (two line breaks); in {@code Refactored.java}
 * it is followed by a raw LF (one line break, CR LF). Raw line-terminator normalization made the
 * two texts equal.
 *
 * <p>The fixture is kept out of the shared corpus because the corpus-wide layout properties insert
 * whitespace at line starts, which inside a text block changes the program.
 */
@Tag("soundness")
class UnicodeEscapeRegressionTest {

  static final String CASE = "regression/unicode-cr-escape-before-line-terminator";

  static Path fixture(String file) throws URISyntaxException {
    URL url = UnicodeEscapeRegressionTest.class.getClassLoader().getResource(CASE + "/" + file);
    if (url == null) {
      throw new IllegalStateException("missing test resource " + CASE + "/" + file);
    }
    return Path.of(url.toURI());
  }

  @Test
  void fixtureBytesAreIntact() throws Exception {
    String escape = "\\" + "u000d";
    assertThat(Files.readString(fixture("Original.java"))).contains(escape + "\rb");
    assertThat(Files.readString(fixture("Refactored.java")))
        .contains(escape + "\nb")
        .doesNotContain("\r");
  }

  @Test
  void theTwoProgramsBehaveDifferently(@TempDir Path work) throws Exception {
    Path witness = fixture("Witness.java");
    var original = WitnessRunner.observe(fixture("Original.java"), witness, work.resolve("o"));
    var refactored = WitnessRunner.observe(fixture("Refactored.java"), witness, work.resolve("r"));
    assertThat(original.value()).endsWith("a<LF><LF>b");
    assertThat(refactored.value()).endsWith("a<LF>b").doesNotContain("<LF><LF>");
    assertThat(refactored).isNotEqualTo(original);
  }

  @Test
  void theVerifierDoesNotProveThem() throws Exception {
    VerificationReport report =
        StageRunner.discover()
            .run(
                VerificationRequest.fromFiles(fixture("Original.java"), fixture("Refactored.java")),
                Deadline.after(Duration.ofSeconds(60)));
    assertThat(report.verdict()).as(report.toString()).isEqualTo(Verdict.INCONCLUSIVE);
    assertThat(report.attempts())
        .filteredOn(a -> a.stageId().equals(ExactTextStage.ID))
        .extracting(Attempt::outcome)
        .containsExactly("NO_MATCH");
  }
}
