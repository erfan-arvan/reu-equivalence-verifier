package reu.verifier.testsupport;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import reu.verifier.api.Stage;

/**
 * Registers extra stages the same way a real plug-in would: by a {@code META-INF/services} file on
 * the class path. The returned loader sees the production registrations (via its parent) plus the
 * extra ones, without the test registrations leaking into other tests.
 */
public final class ServiceRegistration {

  private ServiceRegistration() {}

  public static URLClassLoader loaderWithExtraStages(
      Path tempDir, List<Class<? extends Stage>> stages) throws IOException {
    Path services = tempDir.resolve("META-INF/services");
    Files.createDirectories(services);
    String lines = String.join("\n", stages.stream().map(Class::getName).toList()) + "\n";
    Files.writeString(services.resolve(Stage.class.getName()), lines, StandardCharsets.UTF_8);
    return new URLClassLoader(
        new URL[] {tempDir.toUri().toURL()}, ServiceRegistration.class.getClassLoader());
  }
}
