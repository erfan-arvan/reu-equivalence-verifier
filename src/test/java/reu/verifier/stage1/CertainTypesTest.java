package reu.verifier.stage1;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import spoon.reflect.code.CtLocalVariable;
import spoon.reflect.visitor.filter.TypeFilter;

/**
 * {@link CertainTypes} answers only where the type cannot depend on code outside the file. Spoon's
 * own {@code getType()} guesses in noclasspath mode (it reports {@code int} for {@code int t =
 * unknown();}), so the unknown cases below are the ones that matter for soundness.
 */
class CertainTypesTest {

  private static final String CLASS =
      "class A extends Base {"
          + " int f; final int K = 1; static int s; Integer boxed;"
          + " int own(int v) { return v; }"
          + " int wide(long v) { return 1; }"
          + " <T> int gen(int v) { return v; }"
          + " Integer box(int v) { return v; }"
          + " int m(int p, long q, char c, boolean b, String str, Integer w, int... va) {"
          + "   %s;"
          + "   return 0;"
          + " }"
          + "}";

  private static String typeOf(String initializer) throws Exception {
    SpoonParser.Parsed parsed =
        SpoonParser.parse(String.format(CLASS, "Object probe = " + initializer));
    for (CtLocalVariable<?> local :
        parsed
            .unit()
            .getDeclaredTypes()
            .get(0)
            .getElements(new TypeFilter<>(CtLocalVariable.class))) {
      if (local.getSimpleName().equals("probe")) {
        return String.valueOf(CertainTypes.of(local.getDefaultExpression()));
      }
    }
    throw new AssertionError("probe not found");
  }

  @ParameterizedTest(name = "{0} : {1}")
  @CsvSource(
      delimiterString = " => ",
      quoteCharacter = '`',
      value = {
        "1 => int",
        "1L => long",
        "'x' => char",
        "true => boolean",
        "p => int",
        "q => long",
        "p + 1 => int",
        "p + q => long",
        "c + c => int",
        "-c => int",
        "p << q => int",
        "p > 1 => boolean",
        "b && p > 1 => boolean",
        "b ? p : 2 => int",
        "p = 3 => int",
        "p++ => int",
        "f => int",
        "this.f => int",
        "s => int",
        "own(p) => int",
        "own(p + 1) => int",
      })
  void certain(String expression, String type) throws Exception {
    assertThat(typeOf(expression)).isEqualTo(type);
  }

  @ParameterizedTest(name = "{0} : unknown")
  @CsvSource(
      delimiterString = " => ",
      quoteCharacter = '`',
      value = {
        "unknown() => guessed by Spoon",
        "helper.size() => unresolved receiver",
        "Helper.CONSTANT => unresolved type",
        "box(p) => returns Integer",
        "w => boxed parameter",
        "boxed => boxed field",
        "wide(p) => parameter is wider than the argument",
        "gen(p) => generic method",
        "str.length() => JDK method",
        "Integer.MAX_VALUE => JDK field",
        "va[0] => array read",
        "(int) q => cast",
        "b ? p : q => branches of different types",
        "p + str => string concatenation",
        "null => null literal",
        "\"s\" => string literal",
      })
  void unknown(String expression, String why) throws Exception {
    assertThat(typeOf(expression)).as(why).isEqualTo("null");
  }
}
