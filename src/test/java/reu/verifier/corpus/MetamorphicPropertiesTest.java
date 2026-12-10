package reu.verifier.corpus;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.Tag;
import reu.verifier.api.Deadline;
import reu.verifier.api.VerificationRequest;
import reu.verifier.runner.StageRunner;
import reu.verifier.runner.Verdict;
import reu.verifier.runner.VerificationReport;
import reu.verifier.testsupport.CorpusCase;

/**
 * Properties that must hold for any input, checked on generated variants:
 *
 * <ul>
 *   <li>symmetry: swapping the two files never changes the verdict;
 *   <li>formatting invariance: reformatting or commenting a file never changes the verdict;
 *   <li>renaming completeness: any consistent, fresh renaming of parameters and locals is proved;
 *   <li>soundness: a renaming that captures a field (so behavior changes) is never proved.
 * </ul>
 */
class MetamorphicPropertiesTest {

  private static final StageRunner RUNNER = StageRunner.discover();

  private static Verdict verdict(String original, String refactored) {
    VerificationReport report =
        RUNNER.run(
            VerificationRequest.ofSources(original, refactored),
            Deadline.after(Duration.ofSeconds(60)));
    return report.verdict();
  }

  // ---------------------------------------------------------------- corpus-based properties

  @Provide
  Arbitrary<CorpusCase> corpusCases() throws IOException {
    return Arbitraries.of(CorpusCase.all());
  }

  @Property(tries = 40)
  void verdictIsSymmetric(@ForAll("corpusCases") CorpusCase c) throws IOException {
    VerificationRequest request = c.request();
    assertThat(verdict(request.refactoredSource(), request.originalSource()))
        .as(c.toString())
        .isEqualTo(verdict(request.originalSource(), request.refactoredSource()));
  }

  @Property(tries = 40)
  void reformattingNeverChangesTheVerdict(
      @ForAll("corpusCases") CorpusCase c, @ForAll("layoutSeeds") List<Integer> seed)
      throws IOException {
    VerificationRequest request = c.request();
    String reformatted = relayout(request.originalSource(), seed);

    assertThat(verdict(reformatted, request.refactoredSource()))
        .as(c + " reformatted:\n" + reformatted)
        .isEqualTo(verdict(request.originalSource(), request.refactoredSource()));
  }

  @Property(tries = 40)
  void aFileIsEquivalentToItsReformattedSelf(
      @ForAll("corpusCases") CorpusCase c, @ForAll("layoutSeeds") List<Integer> seed)
      throws IOException {
    String source = c.request().originalSource();
    Verdict self = verdict(source, source);
    // Every corpus file is equivalent to itself (stage 0). Its reformatted copy is too, unless
    // stage 1 cannot read the file at all (e.g. the syntax-error and reserved-prefix cases).
    assertThat(self).isEqualTo(Verdict.EQUIVALENT);
    Verdict reformatted = verdict(source, relayout(source, seed));
    if (!c.label().equals(CorpusCase.OUT_OF_SCOPE)) {
      assertThat(reformatted).as(c.toString()).isEqualTo(Verdict.EQUIVALENT);
    }
  }

  @Provide
  Arbitrary<List<Integer>> layoutSeeds() {
    return Arbitraries.integers().between(0, 5).list().ofMinSize(1).ofMaxSize(200);
  }

  /**
   * Changes layout only: extra indentation, blank lines and end-of-line comments after lines that
   * end in {@code ;}, <code>{</code> or <code>}</code>. The corpus has no text blocks and no
   * multi-line comments spanning such lines, so this never changes meaning.
   */
  static String relayout(String source, List<Integer> seed) {
    String[] lines = source.split("\n", -1);
    StringBuilder out = new StringBuilder();
    for (int i = 0; i < lines.length; i++) {
      String line = lines[i];
      int choice = seed.get(i % seed.size());
      String trimmed = line.stripTrailing();
      boolean endsStatement =
          trimmed.endsWith(";") || trimmed.endsWith("{") || trimmed.endsWith("}");
      switch (choice) {
        case 1 -> line = "    " + line;
        case 2 -> line = endsStatement ? trimmed + " // generated comment" : line;
        case 3 -> line = endsStatement ? trimmed + " /* c */" : line;
        case 4 -> out.append("\n");
        default -> {}
      }
      out.append(line);
      if (i < lines.length - 1) {
        out.append('\n');
      }
    }
    return out.toString();
  }

  // ---------------------------------------------------------------- template-based properties

  /** Variables of the template: two parameters, two locals, one loop variable. */
  private static final List<String> SLOTS = List.of("P", "Q", "A", "B", "I");

  private static final String TEMPLATE =
      String.join(
          "\n",
          "class Subject {",
          "    int total = 3;",
          "",
          "    int compute(int P, int Q) {",
          "        int A = P * 2;",
          "        int B = A - Q;",
          "        for (int I = 0; I < Q; I++) {",
          "            B += I + total;",
          "        }",
          "        return B * 10 + A;",
          "    }",
          "}");

  private static final Set<String> TAKEN =
      Set.of(
          "total",
          "compute",
          "Subject",
          "int",
          "for",
          "return",
          "class",
          "do",
          "if",
          "in",
          "new",
          "try",
          "var",
          "byte",
          "case",
          "char",
          "else",
          "enum",
          "goto",
          "long",
          "this",
          "void",
          "break",
          "catch",
          "const",
          "final",
          "float",
          "short",
          "super",
          "throw",
          "while",
          "yield",
          "record",
          "assert",
          "double",
          "import",
          "native",
          "public",
          "static",
          "switch",
          "throws",
          "boolean",
          "default",
          "extends",
          "finally",
          "package",
          "private",
          "abstract",
          "continue",
          "volatile",
          "interface",
          "protected",
          "transient",
          "implements",
          "instanceof",
          "strictfp",
          "synchronized",
          "true",
          "false",
          "null",
          "sealed",
          "permits",
          "when");

  static String instantiate(Map<String, String> names) {
    String text = TEMPLATE;
    for (String slot : SLOTS) {
      text = text.replaceAll("\\b" + slot + "\\b", names.get(slot));
    }
    return text;
  }

  @Provide
  Arbitrary<Map<String, String>> namings() {
    Arbitrary<String> identifier =
        Arbitraries.strings()
            .withChars("abcdefghijklmnopqrstuvwxyz")
            .ofMinLength(1)
            .ofMaxLength(8)
            .filter(s -> !TAKEN.contains(s));
    return identifier
        .list()
        .ofSize(SLOTS.size())
        .uniqueElements()
        .map(
            list -> {
              Map<String, String> names = new java.util.LinkedHashMap<>();
              for (int i = 0; i < SLOTS.size(); i++) {
                names.put(SLOTS.get(i), list.get(i));
              }
              return names;
            });
  }

  @Property(tries = 25)
  void anyConsistentFreshRenamingIsProved(
      @ForAll("namings") Map<String, String> first, @ForAll("namings") Map<String, String> second) {
    assertThat(verdict(instantiate(first), instantiate(second)))
        .as(first + " vs " + second)
        .isEqualTo(Verdict.EQUIVALENT);
  }

  /**
   * Renaming one local to the field's name makes the loop read the local instead of the field. The
   * local holds {@code P * 2}, which is even, while the field is 3, so the programs differ.
   */
  @Property(tries = 25)
  @Tag("soundness")
  void renamingThatCapturesTheFieldIsNeverProved(
      @ForAll("namings") Map<String, String> first, @ForAll("namings") Map<String, String> second) {
    Map<String, String> capturing = new java.util.LinkedHashMap<>(second);
    capturing.put("A", "total");
    // The field declaration keeps its name; only the local A becomes "total".
    String refactored = instantiate(capturing);
    assertThat(refactored).contains("int total = " + capturing.get("P") + " * 2;");

    assertThat(verdict(instantiate(first), refactored))
        .as("FALSE EQUIVALENCE for " + capturing)
        .isEqualTo(Verdict.INCONCLUSIVE);
  }

  @Property(tries = 10)
  void templateNamingsAreValid(@ForAll("namings") Map<String, String> names) {
    Set<String> distinct = new HashSet<>(names.values());
    assertThat(distinct).hasSize(SLOTS.size());
    List<String> used = new ArrayList<>(names.values());
    assertThat(used).doesNotContainAnyElementsOf(TAKEN);
  }
}
