package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import reu.verifier.api.Deadline;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.declaration.CtMethod;
import spoon.reflect.declaration.CtType;

/**
 * Method snippets with annotations. A wrapped method has no supertype, so {@code @Override} on it
 * must not make the snippet unparsable; everywhere else an {@code @Override} error stays an error.
 */
class AnnotatedSnippetTest {

  private static final String BODY =
      "{\n"
          + "    if (cacheSize == numberOfBuckets - 1) {\n"
          + "        unifier.process(tuple);\n"
          + "    }\n"
          + "    currentList.add(tuple);\n"
          + "}\n";

  private static final String OVERRIDE = "@Override\npublic void process(Object tuple) " + BODY;

  private static CtType<?> wrappedType(String source) throws Exception {
    SpoonParser.Parsed parsed = SpoonParser.parse(source);
    assertThat(parsed.wrapped()).isTrue();
    CtType<?> type = parsed.unit().getDeclaredTypes().get(0);
    assertThat(type.getSimpleName()).isEqualTo(SpoonParser.WRAPPER_CLASS);
    return type;
  }

  private static List<String> annotationNames(String source) throws Exception {
    CtMethod<?> method = wrappedType(source).getMethods().iterator().next();
    return method.getAnnotations().stream()
        .map(a -> a.getAnnotationType().getSimpleName())
        .sorted()
        .toList();
  }

  @Nested
  class Parses {

    @Test
    void overrideOnABareMethod() throws Exception {
      assertThat(annotationNames(OVERRIDE)).containsExactly("Override");
    }

    @Test
    void multipleAnnotations() throws Exception {
      assertThat(
              annotationNames(
                  "@Override\n@SuppressWarnings(\"unchecked\")\n@Deprecated\n"
                      + "public void process(Object tuple) "
                      + BODY))
          .containsExactly("Deprecated", "Override", "SuppressWarnings");
    }

    @Test
    void annotationsOnOneLine() throws Exception {
      assertThat(
              annotationNames(
                  "@Override @SuppressWarnings(\"unchecked\") public void process(Object tuple) "
                      + BODY))
          .containsExactly("Override", "SuppressWarnings");
    }

    @Test
    void unresolvedAnnotationsWithArguments() throws Exception {
      assertThat(
              annotationNames(
                  "@Override\n@Timed(name = \"p\", value = 3)\n@Nullable\n"
                      + "public Object process(Object tuple) { return tuple; }\n"))
          .containsExactly("Nullable", "Override", "Timed");
    }

    @Test
    void javadocBeforeTheAnnotation() throws Exception {
      assertThat(
              annotationNames(
                  "/**\n * Processes one tuple.\n *\n * @param tuple the tuple\n */\n" + OVERRIDE))
          .containsExactly("Override");
    }

    @Test
    void lineAndBlockCommentsBeforeTheAnnotation() throws Exception {
      assertThat(annotationNames("// Processes one tuple.\n" + OVERRIDE))
          .containsExactly("Override");
      assertThat(annotationNames("/* Processes one tuple. */\n" + OVERRIDE))
          .containsExactly("Override");
    }

    @Test
    void javadocBetweenAnnotations() throws Exception {
      assertThat(
              annotationNames(
                  "@SuppressWarnings(\"unchecked\")\n/** doc */\n"
                      + "@Override\npublic void process(Object tuple) "
                      + BODY))
          .containsExactly("Override", "SuppressWarnings");
    }

    @Test
    void severalOverridingMethods() throws Exception {
      CtType<?> type =
          wrappedType(
              "@Override public int hashCode() { return 1; }\n"
                  + "@Override public String toString() { return \"x\"; }\n"
                  + "@Override public void run() { }\n");
      assertThat(type.getMethods()).hasSize(3);
    }

    @Test
    void overrideInsideAnAnonymousClassOfAnUnknownType() throws Exception {
      wrappedType(
          "@Override\npublic Listener make() {\n"
              + "  return new Listener() { @Override public void on(Event e) { } };\n"
              + "}\n");
    }
  }

  @Nested
  class StillRejects {

    @Test
    void overrideThatOverridesNothingInACompilationUnit() {
      assertThatThrownBy(() -> SpoonParser.parse("class A { @Override void f() {} }"))
          .isInstanceOf(SpoonParser.ParseFailure.class)
          .hasMessageContaining("must override or implement a supertype method");
    }

    @Test
    void overrideThatOverridesNothingInANestedClassOfASnippet() {
      assertThatThrownBy(
              () ->
                  SpoonParser.parse(
                      "@Override void f() {}\nclass Inner { @Override void g() {} }\n"))
          .isInstanceOf(SpoonParser.ParseFailure.class)
          .hasMessageContaining("must override or implement a supertype method");
    }

    @Test
    void overrideOnAFieldOfASnippet() {
      assertThatThrownBy(() -> SpoonParser.parse("@Override int count = 0;\n"))
          .isInstanceOf(SpoonParser.ParseFailure.class);
    }

    @Test
    void genuineErrorsInAnAnnotatedSnippet() {
      assertThatThrownBy(
              () -> SpoonParser.parse("@Override\nint f() { int a; int a; return 0; }\n"))
          .isInstanceOf(SpoonParser.ParseFailure.class)
          .hasMessageContaining("Duplicate local variable");
    }
  }

  @Nested
  class ReportsTheSnippetError {

    @Test
    void notTheImplicitClassError() {
      assertThatThrownBy(() -> SpoonParser.parse("@Override\nint f() { return \"s\"; }\n"))
          .isInstanceOf(SpoonParser.ParseFailure.class)
          .hasMessageNotContaining("Compact Source Files")
          .hasMessageNotContaining("Implicitly declared class")
          .hasMessageContaining("line 2");
    }

    @Test
    void forAnUnannotatedSnippetToo() {
      assertThatThrownBy(() -> SpoonParser.parse("int f() { int a; int a; return 0; }\n"))
          .isInstanceOf(SpoonParser.ParseFailure.class)
          .hasMessageContaining("Duplicate local variable")
          .hasMessageNotContaining("Compact Source Files");
    }
  }

  @Nested
  class Stages {

    private StageResult alpha(String original, String refactored) throws Exception {
      return new AlphaRenamingStage()
          .attempt(
              VerificationRequest.ofSources(original, refactored),
              Deadline.after(Duration.ofSeconds(60)));
    }

    private StageResult combined(String original, String refactored) throws Exception {
      return new CombinedStage()
          .attempt(
              VerificationRequest.ofSources(original, refactored),
              Deadline.after(Duration.ofSeconds(60)));
    }

    @Test
    void provesARenamingOfAnAnnotatedMethod() throws Exception {
      assertThat(alpha(OVERRIDE, "/** doc */\n" + OVERRIDE.replace("tuple", "item")))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void provesAnInlinedTempInAnAnnotatedMethod() throws Exception {
      assertThat(
              combined(
                  "@Override\npublic int size(int count) { int n = count + 1; return n * 2; }\n",
                  "@Override\npublic int size(int count) { return (count + 1) * 2; }\n"))
          .isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void doesNotProveWhenAnAnnotationDiffers() throws Exception {
      String plain = "public void process(Object tuple) " + BODY;
      String timed = "@Timed\n" + OVERRIDE;
      assertThat(alpha(OVERRIDE, plain)).isNotInstanceOf(StageResult.Proved.class);
      assertThat(alpha(OVERRIDE, timed)).isNotInstanceOf(StageResult.Proved.class);
      assertThat(combined(OVERRIDE, timed)).isNotInstanceOf(StageResult.Proved.class);
    }

    @Test
    void doesNotProveADifferentBodyBehindTheSameAnnotation() throws Exception {
      assertThat(alpha(OVERRIDE, OVERRIDE.replace("numberOfBuckets - 1", "numberOfBuckets")))
          .isNotInstanceOf(StageResult.Proved.class);
    }
  }
}
