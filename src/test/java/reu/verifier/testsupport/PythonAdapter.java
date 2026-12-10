package reu.verifier.testsupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Calls {@code checkEquivalence} exactly as the pipeline does: a Python import of {@code main.py}
 * followed by a call with three positional arguments. The call's result is checked for its Python
 * types and echoed back as JSON.
 */
public final class PythonAdapter {

  private PythonAdapter() {}

  /** What the Python call returned. */
  public record Call(String result, String reason, Duration elapsed) {}

  private static final String DRIVER =
      String.join(
          "\n",
          "import json, sys",
          "sys.path.insert(0, sys.argv[1])",
          "from main import checkEquivalence",
          "budget = json.loads(sys.argv[4])",
          "value = checkEquivalence(sys.argv[2], sys.argv[3], budget)",
          "assert type(value) is tuple, 'result is not a tuple: %r' % (value,)",
          "assert len(value) == 2, 'tuple length is %d' % len(value)",
          "assert value[0] in ('EQUIVALENT', 'INCONCLUSIVE'), 'unexpected result %r' % (value[0],)",
          "assert isinstance(value[1], str), 'reason is not a str: %r' % (value[1],)",
          "print(json.dumps({'result': value[0], 'reason': value[1]}))");

  public static Call call(Path moduleDir, Path original, Path refactored, Object budgetSeconds)
      throws IOException, InterruptedException {
    return call(moduleDir, original, refactored, budgetSeconds, Map.of(), Duration.ofMinutes(2));
  }

  public static Call call(
      Path moduleDir,
      Path original,
      Path refactored,
      Object budgetSeconds,
      Map<String, String> env,
      Duration limit)
      throws IOException, InterruptedException {
    String budgetJson = new ObjectMapper().writeValueAsString(budgetSeconds);
    Processes.Result result =
        Processes.run(
            List.of(
                E2eEnvironment.python(),
                "-c",
                DRIVER,
                moduleDir.toString(),
                original.toString(),
                refactored.toString(),
                budgetJson),
            moduleDir,
            env,
            limit);
    if (result.exitCode() != 0) {
      throw new AssertionError(
          "Python call failed (exit "
              + result.exitCode()
              + "):\n"
              + result.stderr()
              + result.stdout());
    }
    JsonNode json = new ObjectMapper().readTree(result.stdout().strip());
    return new Call(json.get("result").asText(), json.get("reason").asText(), result.elapsed());
  }
}
