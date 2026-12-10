package reu.verifier.api;

/** Thrown by {@link Deadline#check()}; the runner reports it as {@link ReasonCode#TIMEOUT}. */
public final class DeadlineExceededException extends Exception {
  private static final long serialVersionUID = 1L;

  public DeadlineExceededException() {
    super("deadline exceeded");
  }
}
