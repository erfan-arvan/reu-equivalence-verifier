package reu.verifier.cli;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import org.checkerframework.checker.nullness.qual.Nullable;
import reu.verifier.api.Deadline;
import reu.verifier.api.ReasonCode;
import reu.verifier.api.StageResult;
import reu.verifier.api.VerificationRequest;
import reu.verifier.runner.Attempt;
import reu.verifier.runner.StageRunner;
import reu.verifier.runner.VerificationReport;

/**
 * Command-line entry point used by the Python adapter.
 *
 * <pre>
 * java -jar reu-verifier.jar --original A.java --refactored B.java [--timeout-ms 60000]
 * </pre>
 *
 * <p>Exit code 0: a JSON report (see {@link ReportJson}) was written to stdout, whatever the
 * verdict. Exit code 2: usage error. Any other exit code: the run crashed; callers must treat it as
 * inconclusive. Nothing but the report is ever written to stdout.
 */
public final class Main {

  static final int EXIT_REPORTED = 0;
  static final int EXIT_USAGE = 2;
  static final long DEFAULT_TIMEOUT_MS = 60_000;

  private static final String USAGE =
      "usage: java -jar reu-verifier.jar --original <file> --refactored <file> [--timeout-ms <ms>]";

  private Main() {}

  public static void main(String[] args) {
    // Keep stdout for the report only: anything a library prints goes to stderr.
    PrintStream report =
        new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
    System.setOut(System.err);
    int code = run(args, report, System.err);
    report.flush();
    System.exit(code); // also stops stage threads abandoned after a timeout
  }

  static int run(String[] args, PrintStream out, PrintStream err) {
    Arguments arguments;
    try {
      arguments = Arguments.parse(args);
    } catch (IllegalArgumentException e) {
      err.println(e.getMessage());
      err.println(USAGE);
      return EXIT_USAGE;
    }

    Deadline deadline = Deadline.after(Duration.ofMillis(arguments.timeoutMs()));
    VerificationReport report;
    try {
      VerificationRequest request =
          VerificationRequest.fromFiles(arguments.original(), arguments.refactored());
      report = StageRunner.discover().run(request, deadline);
    } catch (IOException e) {
      report = failure(ReasonCode.INPUT_ERROR, e.getMessage());
    } catch (RuntimeException | LinkageError e) {
      report = failure(ReasonCode.INTERNAL_ERROR, e.getClass().getName() + ": " + e.getMessage());
    }
    out.println(ReportJson.toJson(report, VersionInfo.describe()));
    return EXIT_REPORTED;
  }

  private static VerificationReport failure(ReasonCode reason, @Nullable String detail) {
    return VerificationReport.inconclusive(
        new Attempt(
            StageRunner.RUNNER_ID,
            StageResult.inconclusive(reason, String.valueOf(detail)),
            Duration.ZERO));
  }

  record Arguments(Path original, Path refactored, long timeoutMs) {

    static Arguments parse(String[] args) {
      Path original = null;
      Path refactored = null;
      long timeoutMs = DEFAULT_TIMEOUT_MS;
      for (int i = 0; i < args.length; i++) {
        String flag = args[i];
        if (i + 1 >= args.length) {
          throw new IllegalArgumentException("missing value for " + flag);
        }
        String value = args[++i];
        switch (flag) {
          case "--original" -> original = Path.of(value);
          case "--refactored" -> refactored = Path.of(value);
          case "--timeout-ms" -> {
            try {
              timeoutMs = Long.parseLong(value);
            } catch (NumberFormatException e) {
              throw new IllegalArgumentException("--timeout-ms must be an integer: " + value);
            }
            if (timeoutMs <= 0) {
              throw new IllegalArgumentException("--timeout-ms must be positive: " + value);
            }
          }
          default -> throw new IllegalArgumentException("unknown option: " + flag);
        }
      }
      if (original == null || refactored == null) {
        throw new IllegalArgumentException("--original and --refactored are required");
      }
      return new Arguments(original, refactored, timeoutMs);
    }
  }
}
