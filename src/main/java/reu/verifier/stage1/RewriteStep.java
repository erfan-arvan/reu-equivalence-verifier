package reu.verifier.stage1;

/**
 * One application of a {@link RewriteRule} at one place in one program, found and checked by the
 * rule on the current state of that program.
 *
 * @param description where and what the step rewrites; also identifies the step when a certificate
 *     is replayed
 * @param action performs the rewrite in place; called at most once, on the model it was found in
 */
record RewriteStep(String description, Runnable action) {

  void apply() {
    action.run();
  }
}
