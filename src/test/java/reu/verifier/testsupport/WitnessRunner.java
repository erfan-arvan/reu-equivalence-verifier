package reu.verifier.testsupport;

import java.io.IOException;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Compiles a corpus program together with its {@code Witness.java} and runs {@code Witness.run()}.
 * Each version gets its own directory and class loader, so both can define the same class names.
 */
public final class WitnessRunner {

  private WitnessRunner() {}

  /** What one execution observed: the returned value or the exception type. */
  public record Observation(String value) {}

  public static Observation observe(Path program, Path witness, Path workDir) throws IOException {
    Path classes = Files.createDirectories(workDir);
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    if (compiler == null) {
      throw new IllegalStateException("tests must run on a JDK, not a JRE");
    }
    StringWriter diagnostics = new StringWriter();
    List<String> options = List.of("-d", classes.toString(), "-proc:none", "-nowarn");
    boolean ok;
    try (var files = compiler.getStandardFileManager(null, null, null)) {
      ok =
          compiler
              .getTask(
                  diagnostics,
                  files,
                  null,
                  options,
                  null,
                  files.getJavaFileObjects(program.toFile(), witness.toFile()))
              .call();
    }
    if (!ok) {
      throw new IllegalStateException(
          "witness does not compile with " + program + ":\n" + diagnostics);
    }
    try (URLClassLoader loader =
        new URLClassLoader(
            new URL[] {classes.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
      Method run = loader.loadClass("Witness").getMethod("run");
      run.setAccessible(true); // corpus classes are package-private
      Object value;
      try {
        value = run.invoke(null);
      } catch (InvocationTargetException e) {
        return new Observation("threw " + e.getCause().getClass().getName());
      }
      return new Observation(render(value));
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException("Witness must declare public static Object run()", e);
    }
  }

  private static String render(Object value) {
    if (value instanceof Object[] array) {
      return Arrays.deepToString(array);
    }
    if (value instanceof int[] array) {
      return Arrays.toString(array);
    }
    return "value " + value;
  }
}
