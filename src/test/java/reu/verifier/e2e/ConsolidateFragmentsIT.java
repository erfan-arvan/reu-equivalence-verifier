package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import reu.verifier.testsupport.CorpusCase;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.PythonAdapter;

/**
 * Consolidate Duplicate Conditional Fragments through the pipeline's interface: {@code
 * checkEquivalence} in {@code main.py}.
 */
class ConsolidateFragmentsIT {

  private static CorpusCase corpusCase(String label, String name) throws Exception {
    return CorpusCase.load(label).stream()
        .filter(c -> c.name().equals(name))
        .findFirst()
        .orElseThrow(() -> new AssertionError("missing corpus case " + label + "/" + name));
  }

  private static PythonAdapter.Call check(Path original, Path refactored) throws Exception {
    return PythonAdapter.call(E2eEnvironment.moduleDir(), original, refactored, 60);
  }

  @Test
  void movingADuplicateFragmentIsEquivalentInBothDirections() throws Exception {
    CorpusCase c = corpusCase(CorpusCase.EQUIVALENT, "consolidate-fragments-postfix-call");
    PythonAdapter.Call forward = check(c.original(), c.refactored());
    PythonAdapter.Call backward = check(c.refactored(), c.original());
    assertThat(forward.result()).isEqualTo("EQUIVALENT");
    assertThat(forward.reason()).startsWith("stage1/consolidate-fragments");
    assertThat(backward.result()).isEqualTo("EQUIVALENT");
    assertThat(backward.reason()).startsWith("stage1/consolidate-fragments");
  }

  @Test
  void movingAFragmentPastAnEffectfulConditionIsInconclusive() throws Exception {
    CorpusCase c =
        corpusCase(
            CorpusCase.NON_EQUIVALENT, "consolidate-fragments-prefix-past-effectful-condition");
    PythonAdapter.Call call = check(c.original(), c.refactored());
    assertThat(call.result()).isEqualTo("INCONCLUSIVE");
    assertThat(call.reason()).contains("stage1/consolidate-fragments: NO_MATCH");
  }
}
