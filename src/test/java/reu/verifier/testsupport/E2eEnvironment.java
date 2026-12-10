package reu.verifier.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import reu.verifier.api.Stage;

/**
 * Locations Failsafe passes to the end-to-end tests (see {@code pom.xml}), plus helpers to build a
 * plug-in jar the way a future stage would be shipped.
 */
public final class E2eEnvironment {

  private E2eEnvironment() {}

  public static Path verifierJar() {
    return existing("reu.verifier.jar");
  }

  public static Path moduleDir() {
    return existing("reu.verifier.moduleDir");
  }

  public static Path testClasses() {
    return existing("reu.verifier.testClasses");
  }

  public static String python() {
    return System.getProperty("reu.verifier.python", "python3");
  }

  private static Path existing(String property) {
    String value = System.getProperty(property);
    if (value == null) {
      throw new IllegalStateException(
          "system property " + property + " is not set; run end-to-end tests with ./mvnw verify");
    }
    Path path = Path.of(value);
    if (!Files.exists(path)) {
      throw new IllegalStateException(property + " does not exist: " + path);
    }
    return path;
  }

  /**
   * Copies {@code baseJar} and adds {@code stages} (compiled test classes) and their {@code
   * META-INF/services} registrations. The verifier's own code in the copy is byte-for-byte
   * unchanged.
   */
  public static Path jarWithExtraStages(
      Path baseJar, Path target, List<Class<? extends Stage>> stages) throws IOException {
    String serviceEntry = "META-INF/services/" + Stage.class.getName();
    try (JarFile in = new JarFile(baseJar.toFile());
        OutputStream file = Files.newOutputStream(target);
        JarOutputStream out = new JarOutputStream(file)) {
      boolean sawServices = false;
      for (JarEntry entry : in.stream().toList()) {
        out.putNextEntry(new JarEntry(entry.getName()));
        try (InputStream data = in.getInputStream(entry)) {
          data.transferTo(out);
        }
        if (entry.getName().equals(serviceEntry)) {
          sawServices = true;
          out.write(("\n" + registrations(stages)).getBytes(StandardCharsets.UTF_8));
        }
        out.closeEntry();
      }
      if (!sawServices) {
        throw new IllegalStateException(baseJar + " has no " + serviceEntry);
      }
      for (Class<? extends Stage> stage : stages) {
        String name = stage.getName().replace('.', '/') + ".class";
        out.putNextEntry(new JarEntry(name));
        Files.copy(testClasses().resolve(name), out);
        out.closeEntry();
      }
    }
    return target;
  }

  private static String registrations(List<Class<? extends Stage>> stages) {
    StringBuilder text = new StringBuilder();
    for (Class<? extends Stage> stage : stages) {
      text.append(stage.getName()).append('\n');
    }
    return text.toString();
  }
}
