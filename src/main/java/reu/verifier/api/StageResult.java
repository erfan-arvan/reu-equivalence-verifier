package reu.verifier.api;

import java.util.Objects;

/**
 * What one stage concluded. There is intentionally no "not equivalent" result: see {@link Stage}.
 */
public sealed interface StageResult permits StageResult.Proved, StageResult.Inconclusive {

  /** Human-readable explanation, kept short enough for a CSV cell. */
  String detail();

  static Proved proved(String justification) {
    return new Proved(justification);
  }

  static Inconclusive inconclusive(ReasonCode reason, String detail) {
    return new Inconclusive(reason, detail);
  }

  /** The stage soundly proved the two programs equivalent. */
  record Proved(String detail) implements StageResult {
    public Proved {
      Objects.requireNonNull(detail, "detail");
    }
  }

  /** The stage could not prove equivalence. This says nothing about non-equivalence. */
  record Inconclusive(ReasonCode reason, String detail) implements StageResult {
    public Inconclusive {
      Objects.requireNonNull(reason, "reason");
      Objects.requireNonNull(detail, "detail");
    }
  }
}
