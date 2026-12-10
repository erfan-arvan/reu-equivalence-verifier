package reu.verifier.testsupport;

import java.io.IOException;
import java.io.Reader;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;
import reu.verifier.api.VerificationRequest;
import reu.verifier.runner.Verdict;

/**
 * One labeled pair from {@code src/test/resources/corpus/<label>/<name>/}.
 *
 * <ul>
 *   <li>{@code Original.java}, {@code Refactored.java}: the pair.
 *   <li>{@code expected.properties}: {@code verdict}, optional {@code provedBy}, optional {@code
 *       <stage id>=<outcome>} expectations, and a {@code description}.
 *   <li>{@code Witness.java} (required for {@code non-equivalent}): class {@code Witness} with
 *       {@code public static Object run()}, compiled and run against each version.
 * </ul>
 */
public record CorpusCase(
    String label,
    String name,
    Path directory,
    Verdict expectedVerdict,
    Optional<String> expectedProvedBy,
    Map<String, String> expectedStageOutcomes,
    String description) {

  public static final String EQUIVALENT = "equivalent";
  public static final String NON_EQUIVALENT = "non-equivalent";
  public static final String OUT_OF_SCOPE = "out-of-scope";

  public Path original() {
    return directory.resolve("Original.java");
  }

  public Path refactored() {
    return directory.resolve("Refactored.java");
  }

  public Optional<Path> witness() {
    Path witness = directory.resolve("Witness.java");
    return Files.isRegularFile(witness) ? Optional.of(witness) : Optional.empty();
  }

  public VerificationRequest request() throws IOException {
    return VerificationRequest.fromFiles(original(), refactored());
  }

  @Override
  public String toString() {
    return label + "/" + name;
  }

  public static Path root() {
    URL url = CorpusCase.class.getClassLoader().getResource("corpus");
    if (url == null) {
      throw new IllegalStateException("corpus not found on the test class path");
    }
    try {
      return Path.of(url.toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  public static List<CorpusCase> all() throws IOException {
    List<CorpusCase> cases = new ArrayList<>();
    for (String label : List.of(EQUIVALENT, NON_EQUIVALENT, OUT_OF_SCOPE)) {
      cases.addAll(load(label));
    }
    return cases;
  }

  public static List<CorpusCase> load(String label) throws IOException {
    Path dir = root().resolve(label);
    try (Stream<Path> children = Files.list(dir)) {
      List<CorpusCase> cases = new ArrayList<>();
      for (Path caseDir : children.filter(Files::isDirectory).sorted().toList()) {
        cases.add(read(label, caseDir));
      }
      return cases;
    }
  }

  private static CorpusCase read(String label, Path dir) throws IOException {
    Properties properties = new Properties();
    try (Reader reader =
        Files.newBufferedReader(dir.resolve("expected.properties"), StandardCharsets.UTF_8)) {
      properties.load(reader);
    }
    Map<String, String> stageOutcomes = new TreeMap<>();
    for (String key : properties.stringPropertyNames()) {
      if (key.contains("/")) {
        stageOutcomes.put(key, properties.getProperty(key).trim());
      }
    }
    String verdict = properties.getProperty("verdict");
    if (verdict == null) {
      throw new IllegalStateException("missing verdict in " + dir);
    }
    return new CorpusCase(
        label,
        dir.getFileName().toString(),
        dir,
        Verdict.valueOf(verdict.trim()),
        Optional.ofNullable(properties.getProperty("provedBy")).map(String::trim),
        Map.copyOf(stageOutcomes),
        properties.getProperty("description", ""));
  }
}
