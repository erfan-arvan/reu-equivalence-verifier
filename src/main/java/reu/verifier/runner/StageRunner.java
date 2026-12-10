package reu.verifier.runner;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.DeadlineExceededException;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.Stage;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;

/**
 * Runs stages in {@link Stage#order()} under one shared {@link Deadline} and stops at the first
 * proof.
 *
 * <p>Before any stage runs, the runner rejects an empty or whitespace-only source with {@link
 * ReasonCode#INPUT_ERROR}. Two blank files are trivially the same program, but in a refactoring
 * pipeline a blank file means an earlier step failed, and {@code EQUIVALENT} would hide that.
 *
 * <p>The runner is fail-closed: a stage that throws, returns {@code null}, or outlives the deadline
 * yields an inconclusive attempt, never a missing or positive result. Each stage runs on its own
 * daemon thread so that a stage which ignores interruption cannot hold the run past the deadline.
 */
public final class StageRunner {

  private static final int MAX_DETAIL_LENGTH = 300;

  /** The attempt id used when the runner itself stops a run before any stage. */
  public static final String RUNNER_ID = "runner";

  private final List<Stage> stages;

  public StageRunner(List<? extends Stage> stages) {
    List<Stage> sorted = new ArrayList<>(Objects.requireNonNull(stages, "stages"));
    sorted.sort(Comparator.comparingInt(Stage::order));
    Set<String> ids = new HashSet<>();
    Set<Integer> orders = new HashSet<>();
    for (Stage stage : sorted) {
      Objects.requireNonNull(stage, "stage");
      String id = Objects.requireNonNull(stage.id(), "stage id");
      if (id.isBlank()) {
        throw new IllegalArgumentException("blank stage id: " + stage.getClass().getName());
      }
      if (!ids.add(id)) {
        throw new IllegalArgumentException("duplicate stage id: " + id);
      }
      if (!orders.add(stage.order())) {
        throw new IllegalArgumentException("duplicate stage order " + stage.order() + " at " + id);
      }
    }
    this.stages = List.copyOf(sorted);
  }

  /** A runner over every stage registered with {@link ServiceLoader} on {@code loader}. */
  public static StageRunner discover(ClassLoader loader) {
    List<Stage> found = new ArrayList<>();
    ServiceLoader.load(Stage.class, loader).forEach(found::add);
    return new StageRunner(found);
  }

  /** A runner over every stage registered on this library's class path. */
  public static StageRunner discover() {
    ClassLoader own = StageRunner.class.getClassLoader();
    return discover(own != null ? own : ClassLoader.getSystemClassLoader());
  }

  /** Stage ids in the order they run. */
  public List<String> stageIds() {
    return stages.stream().map(Stage::id).toList();
  }

  public VerificationReport run(VerificationRequest request, Deadline deadline) {
    Objects.requireNonNull(request, "request");
    Objects.requireNonNull(deadline, "deadline");
    String blank = blankInput(request);
    if (blank != null) {
      return VerificationReport.inconclusive(
          new Attempt(
              RUNNER_ID, StageResult.inconclusive(ReasonCode.INPUT_ERROR, blank), Duration.ZERO));
    }
    List<Attempt> attempts = new ArrayList<>();
    for (Stage stage : stages) {
      if (deadline.isExpired()) {
        attempts.add(
            new Attempt(
                stage.id(),
                StageResult.inconclusive(ReasonCode.SKIPPED, "deadline passed before stage start"),
                Duration.ZERO));
        continue;
      }
      Attempt attempt = runOne(stage, request, deadline);
      attempts.add(attempt);
      if (attempt.proved()) {
        break;
      }
    }
    return VerificationReport.from(attempts);
  }

  private static @Nullable String blankInput(VerificationRequest request) {
    boolean original = request.originalSource().isBlank();
    boolean refactored = request.refactoredSource().isBlank();
    if (original && refactored) {
      return "both sources are empty or whitespace only";
    }
    if (original) {
      return "the original source is empty or whitespace only";
    }
    if (refactored) {
      return "the refactored source is empty or whitespace only";
    }
    return null;
  }

  private static Attempt runOne(Stage stage, VerificationRequest request, Deadline deadline) {
    long start = System.nanoTime();
    FutureTask<StageResult> task = new FutureTask<>(() -> stage.attempt(request, deadline));
    Thread thread = new Thread(task, "reu-stage-" + stage.id());
    thread.setDaemon(true);
    thread.start();

    StageResult result;
    try {
      result = task.get(deadline.remaining().toNanos(), TimeUnit.NANOSECONDS);
      if (result == null) {
        result = StageResult.inconclusive(ReasonCode.INTERNAL_ERROR, "stage returned null");
      } else if (result instanceof StageResult.Proved && deadline.isExpired()) {
        // A proof that arrives after the deadline is not accepted: the caller has stopped waiting.
        result = StageResult.inconclusive(ReasonCode.TIMEOUT, "proof completed after the deadline");
      }
    } catch (TimeoutException e) {
      task.cancel(true);
      result = StageResult.inconclusive(ReasonCode.TIMEOUT, "deadline exceeded");
    } catch (ExecutionException e) {
      result = fromThrowable(e.getCause());
    } catch (CancellationException e) {
      result = StageResult.inconclusive(ReasonCode.INTERNAL_ERROR, "stage was cancelled");
    } catch (InterruptedException e) {
      task.cancel(true);
      Thread.currentThread().interrupt();
      result = StageResult.inconclusive(ReasonCode.INTERNAL_ERROR, "runner was interrupted");
    }
    return new Attempt(stage.id(), truncate(result), Duration.ofNanos(System.nanoTime() - start));
  }

  private static StageResult fromThrowable(@Nullable Throwable cause) {
    if (cause instanceof DeadlineExceededException || cause instanceof InterruptedException) {
      return StageResult.inconclusive(ReasonCode.TIMEOUT, "deadline exceeded");
    }
    String message = cause == null ? "unknown error" : cause.getClass().getName();
    if (cause != null && cause.getMessage() != null) {
      message += ": " + cause.getMessage();
    }
    return StageResult.inconclusive(ReasonCode.INTERNAL_ERROR, message);
  }

  private static StageResult truncate(StageResult result) {
    String detail = result.detail();
    if (detail.length() <= MAX_DETAIL_LENGTH) {
      return result;
    }
    String shortened = detail.substring(0, MAX_DETAIL_LENGTH - 3) + "...";
    if (result instanceof StageResult.Inconclusive inconclusive) {
      return StageResult.inconclusive(inconclusive.reason(), shortened);
    }
    return StageResult.proved(shortened);
  }
}
