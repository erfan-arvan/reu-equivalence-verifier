package reu.verifier.cli;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.runner.Attempt;
import reu.verifier.runner.VerificationReport;

/**
 * The JSON contract between the jar and the Python adapter: one line on stdout.
 *
 * <pre>
 * {"schemaVersion":1, "verifierVersion":"0.1.0+abc1234", "verdict":"EQUIVALENT|INCONCLUSIVE",
 *  "provedBy":"stage1/alpha-renaming" or null,
 *  "attempts":[{"stage":"stage0/exact-text","outcome":"NO_MATCH","detail":"...","millis":3}, ...]}
 * </pre>
 *
 * Bump {@link #SCHEMA_VERSION} on any incompatible change and update {@code main.py} with it.
 */
public final class ReportJson {

  public static final int SCHEMA_VERSION = 1;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private ReportJson() {}

  public static String toJson(VerificationReport report, String verifierVersion) {
    Map<String, @Nullable Object> root = new LinkedHashMap<>();
    root.put("schemaVersion", SCHEMA_VERSION);
    root.put("verifierVersion", verifierVersion);
    root.put("verdict", report.verdict().name());
    root.put("provedBy", report.provedBy().orElse(null));
    List<Map<String, Object>> attempts = new ArrayList<>();
    for (Attempt attempt : report.attempts()) {
      Map<String, Object> entry = new LinkedHashMap<>();
      entry.put("stage", attempt.stageId());
      entry.put("outcome", attempt.outcome());
      entry.put("detail", attempt.result().detail());
      entry.put("millis", attempt.elapsed().toMillis());
      attempts.add(entry);
    }
    root.put("attempts", attempts);
    try {
      return MAPPER.writeValueAsString(root);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("cannot serialize report", e);
    }
  }
}
