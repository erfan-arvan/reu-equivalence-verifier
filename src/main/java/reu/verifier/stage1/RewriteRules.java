package reu.verifier.stage1;

import java.util.List;

/** The registry of rules the combined search may use. A new transformation is added here. */
final class RewriteRules {

  private RewriteRules() {}

  /** Every rule, in the fixed order normalization tries them. */
  static List<RewriteRule> all() {
    return List.of(
        InlineTemp.REWRITE_RULE,
        SlideStatements.REWRITE_RULE,
        ConsolidateConditional.REWRITE_RULE,
        ConsolidateFragments.REWRITE_RULE);
  }
}
