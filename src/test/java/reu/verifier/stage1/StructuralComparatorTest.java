package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import spoon.reflect.declaration.CtCompilationUnit;
import spoon.support.visitor.equals.EqualsVisitor;

class StructuralComparatorTest {

  private static CtCompilationUnit parse(String source) throws Exception {
    return SpoonParser.parse(source).unit();
  }

  @Test
  void identicalSourcesAreEqual() throws Exception {
    String source = "class A { int f(int a) { return a + 1; } }";
    assertThat(StructuralComparator.firstDifference(parse(source), parse(source))).isEmpty();
  }

  @Test
  void ignoresFormattingCommentsAndLiteralBase() throws Exception {
    assertThat(
            StructuralComparator.firstDifference(
                parse("class A { int f() { return 0x1F; } }"),
                parse("class A {\n // c\n int f() {\n return /* x */ 31;\n }\n}")))
        .isEmpty();
  }

  @Test
  void detectsCaseKindThatSpoonEqualsMisses() throws Exception {
    CtCompilationUnit colon =
        parse("class A { void f(int k) { switch (k) { case 1: break; default: break; } } }");
    CtCompilationUnit arrow =
        parse(
            "class A { void f(int k) { switch (k) { case 1 -> { break; } default -> { break; } } } }");
    assertThat(StructuralComparator.firstDifference(colon, arrow)).isPresent();
  }

  /** Documents why the stage does not rely on Spoon's built-in equality alone. */
  @Test
  void spoonEqualsIgnoresCaseKind() throws Exception {
    // With k == 1 the colon version falls through and returns 3; the arrow version returns 1.
    CtCompilationUnit colon =
        parse(
            "class A { int f(int k) { int r = 0; switch (k) { case 1: { r += 1; } default: { r += 2; } } return r; } }");
    CtCompilationUnit arrow =
        parse(
            "class A { int f(int k) { int r = 0; switch (k) { case 1 -> { r += 1; } default -> { r += 2; } } return r; } }");
    assertThat(StructuralComparator.firstDifference(colon, arrow)).isPresent();
    assertThat(
            EqualsVisitor.equals(colon.getDeclaredTypes().get(0), arrow.getDeclaredTypes().get(0)))
        .as("Spoon's EqualsVisitor (if this starts failing, Spoon fixed the gap)")
        .isTrue();
  }

  @Test
  void detectsDifferencesInValuesOperatorsAndStructure() throws Exception {
    String base = "class A { int f(int a) { return a + 1; } }";
    for (String other :
        new String[] {
          "class A { int f(int a) { return a + 2; } }",
          "class A { int f(int a) { return a - 1; } }",
          "class A { int f(int a) { return a + 1 + 0; } }",
          "class A { long f(int a) { return a + 1; } }",
          "class A { public int f(int a) { return a + 1; } }",
          "class A { int f(final int a) { return a + 1; } }",
          "class A { int f(int b) { return b + 1; } }",
          "class B { int f(int a) { return a + 1; } }",
          "package p; class A { int f(int a) { return a + 1; } }",
        }) {
      assertThat(StructuralComparator.firstDifference(parse(base), parse(other)))
          .as(other)
          .isPresent();
    }
  }

  @Test
  void bracesAroundASingleStatementDoNotMatter() throws Exception {
    assertThat(
            StructuralComparator.firstDifference(
                parse("class A { int f(int a) { if (a > 0) return 1; return 0; } }"),
                parse("class A { int f(int a) { if (a > 0) { return 1; } return 0; } }")))
        .isEmpty();
  }

  @Test
  void explicitAndImplicitThisAreStillDistinguished() throws Exception {
    // Conservative on purpose: with an incomplete class path, "f" might not be "this.f".
    assertThat(
            StructuralComparator.firstDifference(
                parse("class A extends Unknown { int g() { return f; } }"),
                parse("class A extends Unknown { int g() { return this.f; } }")))
        .isPresent();
  }

  @Test
  void typesFromTheJdkDoNotCauseRunawayComparison() throws Exception {
    String source =
        "class A { Integer f(java.util.List<Integer> xs) { Integer t = 0; return t + xs.size(); } }";
    assertThat(StructuralComparator.firstDifference(parse(source), parse(source))).isEmpty();
  }

  @Test
  void reportsWhereTheModelsDiffer() throws Exception {
    assertThat(
            StructuralComparator.firstDifference(
                parse("class A { int f() { return 1; } }"),
                parse("class A { int f() { return 2; } }")))
        .hasValueSatisfying(d -> assertThat(d).contains("VALUE").contains("1 vs 2"));
  }
}
