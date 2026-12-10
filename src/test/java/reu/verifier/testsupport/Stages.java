package reu.verifier.testsupport;

import java.util.concurrent.atomic.AtomicInteger;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/** Small configurable stages for runner tests. */
public final class Stages {

  private Stages() {}

  /** Behavior of a test stage. */
  @FunctionalInterface
  public interface Body {
    StageResult attempt(VerificationRequest request, Deadline deadline) throws Exception;
  }

  /** A stage that counts its invocations. */
  public static final class Counting implements Stage {
    private final String id;
    private final int order;
    private final Body body;
    private final AtomicInteger calls = new AtomicInteger();

    Counting(String id, int order, Body body) {
      this.id = id;
      this.order = order;
      this.body = body;
    }

    @Override
    public String id() {
      return id;
    }

    @Override
    public int order() {
      return order;
    }

    @Override
    public StageResult attempt(VerificationRequest request, Deadline deadline) throws Exception {
      calls.incrementAndGet();
      return body.attempt(request, deadline);
    }

    public int calls() {
      return calls.get();
    }
  }

  public static Counting of(String id, int order, Body body) {
    return new Counting(id, order, body);
  }

  public static Counting proving(String id, int order) {
    return of(id, order, (r, d) -> StageResult.proved("proved by " + id));
  }

  public static Counting noMatch(String id, int order) {
    return of(id, order, (r, d) -> StageResult.inconclusive(ReasonCode.NO_MATCH, "no match"));
  }

  public static Counting throwing(String id, int order, RuntimeException exception) {
    return of(
        id,
        order,
        (r, d) -> {
          throw exception;
        });
  }

  /** Sleeps (interruptibly) for {@code millis}, then proves. */
  public static Counting sleepingThenProving(String id, int order, long millis) {
    return of(
        id,
        order,
        (r, d) -> {
          Thread.sleep(millis);
          return StageResult.proved("late proof");
        });
  }

  public static final VerificationRequest ANY_REQUEST =
      VerificationRequest.ofSources("class A {}", "class B {}");
}
