package reu.verifier.api;

/**
 * One verification technique, e.g. exact-text comparison, alpha-renaming, bounded model checking.
 *
 * <p>Stages are discovered with {@link java.util.ServiceLoader}: an implementation is registered by
 * listing its class name in {@code META-INF/services/reu.verifier.api.Stage}. The runner orders
 * stages by {@link #order()}, gives each the time left on the shared {@link Deadline}, and stops at
 * the first stage that returns {@link StageResult.Proved}. Adding a stage therefore never requires
 * changing the runner, the CLI, or the Python adapter.
 *
 * <h2>Contract (soundness)</h2>
 *
 * <ul>
 *   <li>Return {@link StageResult.Proved} <em>only</em> if the stage has a sound argument that the
 *       two programs have the same observable behavior for all admissible inputs. When in doubt,
 *       return {@link StageResult.Inconclusive}.
 *   <li>A stage never claims non-equivalence. A counterexample found by a stage is reported as
 *       inconclusive; only a replayed witness from differential testing disproves equivalence.
 *   <li>Exceptions, including {@link DeadlineExceededException}, are allowed: the runner turns them
 *       into an inconclusive result. A stage must not swallow interruption to keep running.
 *   <li>Implementations must be public, have a public no-argument constructor, and be stateless or
 *       thread-safe; one instance may serve many requests.
 * </ul>
 */
public interface Stage {

  /** Stable identifier written to reports, e.g. {@code "stage1/alpha-renaming"}. */
  String id();

  /** Position in the pipeline; lower runs first. Must be unique across registered stages. */
  int order();

  /**
   * Attempts to prove {@code request.originalSource()} and {@code request.refactoredSource()}
   * equivalent before {@code deadline} expires.
   */
  StageResult attempt(VerificationRequest request, Deadline deadline) throws Exception;
}
