package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class SpoonParserTest {

  @Test
  void parsesACompilationUnit() throws Exception {
    SpoonParser.Parsed parsed = SpoonParser.parse("package p; class A { int f() { return 1; } }");
    assertThat(parsed.wrapped()).isFalse();
    assertThat(parsed.unit().getDeclaredTypes()).hasSize(1);
  }

  @Test
  void wrapsABareMethod() throws Exception {
    SpoonParser.Parsed parsed = SpoonParser.parse("int f(int a) { return a; }");
    assertThat(parsed.wrapped()).isTrue();
    assertThat(parsed.unit().getDeclaredTypes().get(0).getSimpleName())
        .isEqualTo(SpoonParser.WRAPPER_CLASS);
  }

  @Test
  void toleratesMissingDependencies() throws Exception {
    SpoonParser.parse(
        "import com.acme.Widget; class A extends Base implements Api {"
            + " Widget w = Factory.create(); int f() { return helper(field) + w.size(); } }");
  }

  @Test
  void rejectsSyntaxErrorsWithLineNumbers() {
    assertThatThrownBy(() -> SpoonParser.parse("class A {\n int f() { return 1 +; }\n}"))
        .isInstanceOf(SpoonParser.ParseFailure.class)
        .hasMessageContaining("line 2");
  }

  @Test
  void rejectsGenuineCompileErrors() {
    assertThatThrownBy(() -> SpoonParser.parse("class A { int f() { int a; int a; return 0; } }"))
        .isInstanceOf(SpoonParser.ParseFailure.class)
        .hasMessageContaining("Duplicate local variable");
    assertThatThrownBy(() -> SpoonParser.parse("class A { int f() { return \"s\"; } }"))
        .isInstanceOf(SpoonParser.ParseFailure.class);
  }

  @Test
  void rejectsDuplicateTypes() {
    assertThatThrownBy(() -> SpoonParser.parse("class A {} class A {}"))
        .isInstanceOf(SpoonParser.ParseFailure.class);
  }

  @Test
  void rejectsEmptyInput() {
    assertThatThrownBy(() -> SpoonParser.parse("")).isInstanceOf(SpoonParser.ParseFailure.class);
  }

  @Test
  void dropsComments() throws Exception {
    SpoonParser.Parsed parsed =
        SpoonParser.parse("class A { /* c */ int f() { return 1; } // d\n }");
    assertThat(parsed.unit().getDeclaredTypes().get(0).getComments()).isEmpty();
  }
}
