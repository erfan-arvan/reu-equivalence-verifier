package reu.verifier.api;

import java.time.Duration;
import java.util.Objects;

/**
 * A single point in time shared by all stages of one verification run. The runner enforces it from
 * the outside; stages may also call {@link #check()} between expensive steps to stop early.
 */
public final class Deadline {

  private final long expiresAtNanos;

  private Deadline(long expiresAtNanos) {
    this.expiresAtNanos = expiresAtNanos;
  }

  /** A deadline {@code budget} from now. Negative budgets are treated as zero. */
  public static Deadline after(Duration budget) {
    Objects.requireNonNull(budget, "budget");
    long nanos = budget.isNegative() ? 0 : saturatedNanos(budget);
    long now = System.nanoTime();
    long expiry = now + nanos;
    if (expiry < now) { // overflow
      expiry = Long.MAX_VALUE;
    }
    return new Deadline(expiry);
  }

  /** Time left, never negative. */
  public Duration remaining() {
    long left = expiresAtNanos - System.nanoTime();
    return left <= 0 ? Duration.ZERO : Duration.ofNanos(left);
  }

  public boolean isExpired() {
    return expiresAtNanos - System.nanoTime() <= 0;
  }

  /** Throws if the deadline has passed or the current thread was interrupted. */
  public void check() throws DeadlineExceededException {
    if (Thread.currentThread().isInterrupted() || isExpired()) {
      throw new DeadlineExceededException();
    }
  }

  private static long saturatedNanos(Duration d) {
    try {
      return d.toNanos();
    } catch (ArithmeticException e) {
      return Long.MAX_VALUE;
    }
  }
}
