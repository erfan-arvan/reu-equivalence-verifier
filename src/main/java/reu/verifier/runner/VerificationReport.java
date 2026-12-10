package reu.verifier.runner;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The result of a whole run.
 *
 * <p>Invariant: the verdict is {@link Verdict#EQUIVALENT} exactly when the last attempt is a proof,
 * and {@code provedBy} names that stage.
 *
 * <p>The Optional Checker discourages {@code Optional} fields and parameters, because an {@code
 * Optional} variable can itself be null. A record component is both, so the two warnings are
 * suppressed here, and only here: {@code provedBy} is the public, documented way to say "no stage
 * proved it", and the compact constructor rejects a null {@code Optional}.
 */
@SuppressWarnings({"optional:optional.field", "optional:optional.parameter"})
public record VerificationReport(
    Verdict verdict, Optional<String> provedBy, List<Attempt> attempts) {

  public VerificationReport {
    Objects.requireNonNull(verdict, "verdict");
    Objects.requireNonNull(provedBy, "provedBy");
    attempts = List.copyOf(attempts);
    boolean lastProved = !attempts.isEmpty() && attempts.get(attempts.size() - 1).proved();
    if ((verdict == Verdict.EQUIVALENT) != lastProved
        || (verdict == Verdict.EQUIVALENT) != provedBy.isPresent()) {
      throw new IllegalArgumentException("inconsistent report: " + verdict + " " + attempts);
    }
    if (provedBy.isPresent()
        && !provedBy.get().equals(attempts.get(attempts.size() - 1).stageId())) {
      throw new IllegalArgumentException("provedBy does not match the proving attempt");
    }
  }

  static VerificationReport from(List<Attempt> attempts) {
    if (!attempts.isEmpty() && attempts.get(attempts.size() - 1).proved()) {
      String stage = attempts.get(attempts.size() - 1).stageId();
      return new VerificationReport(Verdict.EQUIVALENT, Optional.of(stage), attempts);
    }
    return new VerificationReport(Verdict.INCONCLUSIVE, Optional.empty(), attempts);
  }

  /** A report for a run that could not start, e.g. because an input file is unreadable. */
  public static VerificationReport inconclusive(Attempt reason) {
    if (reason.proved()) {
      throw new IllegalArgumentException("not an inconclusive attempt");
    }
    return new VerificationReport(Verdict.INCONCLUSIVE, Optional.empty(), List.of(reason));
  }
}
