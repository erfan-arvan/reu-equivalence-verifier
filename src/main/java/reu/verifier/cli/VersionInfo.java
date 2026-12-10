package reu.verifier.cli;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;

/** The verifier's version and git commit, recorded in every report for reproducibility. */
final class VersionInfo {

  private VersionInfo() {}

  static String describe() {
    Properties properties = new Properties();
    try (InputStream in =
        VersionInfo.class.getResourceAsStream("/reu-verifier-version.properties")) {
      if (in != null) {
        properties.load(in);
      }
    } catch (IOException e) {
      return "unknown";
    }
    String version = resolved(properties.getProperty("version"), "unknown");
    String commit = resolved(properties.getProperty("commit"), null);
    if (commit == null) {
      return version;
    }
    boolean dirty = "true".equals(properties.getProperty("dirty"));
    return version + "+" + commit + (dirty ? ".dirty" : "");
  }

  /** Maven leaves {@code ${...}} in place when a property is unavailable. */
  private static @PolyNull String resolved(@Nullable String value, @PolyNull String fallback) {
    return value == null || value.isBlank() || value.contains("${") ? fallback : value;
  }
}
