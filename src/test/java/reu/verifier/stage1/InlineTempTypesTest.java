package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * Inline Temp beyond {@code int}: any type, primitive or reference, whose value {@code T x = e;}
 * stores unchanged ({@link Substitution}). Every pair that is declined here changes a conversion,
 * the static type at the use, or constant folding, or has a type that is not certain without a
 * class path.
 */
class InlineTempTypesTest {

  /** Members shared by the pairs: an effectful call and overloads that tell types apart. */
  private static final String MEMBERS =
      "int calls; String name = \"n\";"
          + " void log() { calls++; }"
          + " int sum(int[] v) { return v.length; }"
          + " String describe(Object o) { return \"object\"; }"
          + " String describe(String s) { return \"string\"; }";

  private static StageResult inline(String originalBody, String refactoredBody) throws Exception {
    return new InlineTempStage()
        .attempt(
            VerificationRequest.ofSources(
                "class A { " + MEMBERS + " " + originalBody + " }",
                "class A { " + MEMBERS + " " + refactoredBody + " }"),
            Deadline.after(Duration.ofSeconds(60)));
  }

  private static void assertDeclined(StageResult result) {
    assertThat(result).isInstanceOf(StageResult.Inconclusive.class);
    assertThat(((StageResult.Inconclusive) result).reason()).isEqualTo(ReasonCode.NO_MATCH);
  }

  @Nested
  class ExactTypes {

    private static final String CLASS =
        "import java.util.*;"
            + " class A<E> { E fe; String field;"
            + " String text() { return \"t\"; }"
            + " <T> void m(String str, Integer w, T tp, List<String> ls, List<?> lw, int p,"
            + "     boolean c, String... va) {"
            + "   Object probe = %s;"
            + " } }";

    private String exactTypeOf(String initializer) throws Exception {
      SpoonParser.Parsed parsed = SpoonParser.parse(String.format(CLASS, initializer));
      for (CtLocalVariable<?> local :
          parsed
              .unit()
              .getDeclaredTypes()
              .get(0)
              .getElements(new TypeFilter<>(CtLocalVariable.class))) {
        if (local.getSimpleName().equals("probe")) {
          return String.valueOf(CertainTypes.exact(local.getDefaultExpression()));
        }
      }
      throw new AssertionError("probe not found");
    }

    @ParameterizedTest(name = "{0} : {1}")
    @CsvSource(
        delimiterString = " => ",
        quoteCharacter = '`',
        value = {
          "p => int",
          "p > 0 => boolean",
          "`\"s\"` => java.lang.String",
          "str => java.lang.String",
          "w => java.lang.Integer",
          "tp => T",
          "ls => java.util.List<java.lang.String>",
          "new StringBuilder() => java.lang.StringBuilder",
          "new ArrayList<String>() => java.util.ArrayList<java.lang.String>",
          "new int[3] => int[]",
          "`new String[] {\"a\"}` => java.lang.String[]",
        })
    void certain(String initializer, String type) throws Exception {
      assertThat(exactTypeOf(initializer)).isEqualTo(type);
    }

    @ParameterizedTest(name = "{0} : {1}")
    @CsvSource(
        delimiterString = " => ",
        quoteCharacter = '`',
        value = {
          "null => the null type, not a declared type",
          "new ArrayList<>() => diamond: inferred from the target",
          "lw => wildcard: reads are capture-converted",
          "va => varargs parameter",
          "field => field read",
          "fe => field of a type variable",
          "text() => call",
          "(String) str => cast",
          "c ? str : str => reference conditional: a poly expression",
          "`new Object() { }` => anonymous class",
        })
    void unknown(String initializer, String why) throws Exception {
      assertThat(exactTypeOf(initializer)).isEqualTo("null");
    }
  }

  @Nested
  class Proves {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "int f(int a) { boolean big = a > 10; if (big) { return 1; } return 0; }"
              + " ## int f(int a) { if (a > 10) { return 1; } return 0; } ## boolean flag",
          "long f(long a) { long t = a * 2; return t + 1; }"
              + " ## long f(long a) { return a * 2 + 1; } ## long arithmetic",
          "int f(char c0) { char c = c0; return c + 1; }"
              + " ## int f(char c0) { return c0 + 1; } ## char copy",
          "int f(String s) { String t = s; return t.length(); }"
              + " ## int f(String s) { return s.length(); } ## String parameter as a call target",
          "String f() { StringBuilder sb = new StringBuilder(); return sb.append(name).toString(); }"
              + " ## String f() { return new StringBuilder().append(name).toString(); }"
              + " ## instance creation as a call target",
          "int f(java.util.List<String> xs) { java.util.List<String> ys = xs; return ys.size(); }"
              + " ## int f(java.util.List<String> xs) { return xs.size(); } ## generic type",
          "<T> T f(T a) { T b = a; return b; }" + " ## <T> T f(T a) { return a; } ## type variable",
          "Integer f(Integer a) { Integer b = a; return b; }"
              + " ## Integer f(Integer a) { return a; } ## boxed type, no conversion",
          "int f(int n) { int[] v = new int[n]; return sum(v); }"
              + " ## int f(int n) { return sum(new int[n]); } ## array creation",
          "String f(String p) { final String s = \"a\"; return s + p; }"
              + " ## String f(String p) { return \"a\" + p; } ## final String constant",
          "String f(String s) { String t = s; return describe(t); }"
              + " ## String f(String s) { return describe(s); } ## same overload selected",
          "String f(String s) { return describe(s); }"
              + " ## String f(String s) { String t = s; return describe(t); }"
              + " ## Extract Variable (temporary in the refactored method)",
        })
    void inlines(String original, String refactored, String why) throws Exception {
      assertThat(inline(original, refactored)).isInstanceOf(StageResult.Proved.class);
    }

    @Test
    void combinedSlidesABooleanFlagThenInlinesIt() throws Exception {
      StageResult result =
          new CombinedStage()
              .attempt(
                  VerificationRequest.ofSources(
                      "class A { "
                          + MEMBERS
                          + " int f(int a) { boolean big = a > 10; log();"
                          + " if (big) { return 1; } return 0; } }",
                      "class A { "
                          + MEMBERS
                          + " int f(int a) { log(); if (a > 10) { return 1; } return 0; } }"),
                  Deadline.after(Duration.ofSeconds(60)));
      assertThat(result).isInstanceOf(StageResult.Proved.class);
    }
  }

  @Nested
  class Declines {

    @ParameterizedTest(name = "[{index}] {2}")
    @CsvSource(
        delimiterString = " ## ",
        value = {
          "long f(int a) { long t = a; return t; }"
              + " ## long f(int a) { return a; } ## widening primitive conversion",
          "Integer f() { Integer t = 5; return t; }"
              + " ## Integer f() { return 5; } ## boxing conversion",
          "int f(Integer w) { int t = w; return t; }"
              + " ## int f(Integer w) { return w; } ## unboxing conversion",
          "String f(String s) { Object o = s; return describe(o); }"
              + " ## String f(String s) { return describe(s); }"
              + " ## reference widening: describe(String) would be selected instead",
          "String f() { String s = null; return describe(s); }"
              + " ## String f() { return describe(null); } ## null literal",
          "int f() { java.util.ArrayList<String> l = new java.util.ArrayList<>(); return l.size(); }"
              + " ## int f() { return new java.util.ArrayList<>().size(); } ## diamond",
          "int f(java.util.List<?> xs) { java.util.List<?> ys = xs; return ys.size(); }"
              + " ## int f(java.util.List<?> xs) { return xs.size(); } ## wildcard type",
          "double f(double a, double b) { double t = a * b; return t + 1.0; }"
              + " ## double f(double a, double b) { return a * b + 1.0; } ## double: value set",
          "float f(float a, float b) { float t = a * b; return t + 1.0f; }"
              + " ## float f(float a, float b) { return a * b + 1.0f; } ## float: value set",
          "boolean f() { String s = \"a\"; return (s + \"b\") == \"ab\"; }"
              + " ## boolean f() { return (\"a\" + \"b\") == \"ab\"; }"
              + " ## constant into a non-final temporary",
          "int f() { String s = text(); return s.length(); }"
              + " ## int f() { return text().length(); } ## initializer type not certain (call)",
          "int f() { String s = name; return s.length(); }"
              + " ## int f() { return name.length(); } ## initializer type not certain (field)",
          "String f(boolean c, String a) { String s = c ? a : name; return s; }"
              + " ## String f(boolean c, String a) { return c ? a : name; }"
              + " ## reference conditional",
          "int f(String s) { String t = s; return t.length() + t.length(); }"
              + " ## int f(String s) { return s.length() + s.length(); } ## two uses",
        })
    void doesNotInline(String original, String refactored, String why) throws Exception {
      assertDeclined(
          inline(
              original + " String text() { return name; }",
              refactored + " String text() { return name; }"));
    }
  }
}
