package reu.verifier.api;

/** Why a stage, or the run as a whole, ended without a proof. */
public enum ReasonCode {
  /** The stage understood both programs but they are not related by anything it can prove. */
  NO_MATCH,
  /**
   * A program could not be parsed, or has compile errors that are not just missing dependencies.
   */
  PARSE_ERROR,
  /** A program uses a construct outside the stage's allow-list. */
  UNSUPPORTED_CONSTRUCT,
  /** A name could not be bound to its declaration reliably. */
  UNRESOLVED_BINDING,
  /** An input file could not be read. */
  INPUT_ERROR,
  /** The stage ran out of time. */
  TIMEOUT,
  /** The stage did not run because the deadline had already passed. */
  SKIPPED,
  /** An external tool (solver, model checker, ...) failed. */
  TOOL_ERROR,
  /** The stage threw an unexpected exception or broke its contract. */
  INTERNAL_ERROR
}
