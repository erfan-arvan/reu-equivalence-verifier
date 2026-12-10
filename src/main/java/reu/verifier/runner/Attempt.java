package reu.verifier.runner;

import java.time.Duration;
import java.util.Objects;
import reu.verifier.api.StageResult;

/** The record of one stage's run. */
public record Attempt(String stageId, StageResult result, Duration elapsed) {

  public Attempt {
    Objects.requireNonNull(stageId, "stageId");
    Objects.requireNonNull(result, "result");
    Objects.requireNonNull(elapsed, "elapsed");
  }

  public boolean proved() {
    return result instanceof StageResult.Proved;
  }

  /** {@code "PROVED"} or the {@link reu.verifier.api.ReasonCode} name. */
  public String outcome() {
    if (result instanceof StageResult.Inconclusive inconclusive) {
      return inconclusive.reason().name();
    }
    return "PROVED";
  }
}
