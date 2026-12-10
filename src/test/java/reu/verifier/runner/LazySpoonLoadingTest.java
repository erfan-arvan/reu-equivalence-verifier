package reu.verifier.runner;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The shared request carries no Spoon model: Stage 0 works on text, and Spoon is loaded only when
 * Stage 1 actually runs. Checked in an isolated class loader so other tests cannot have loaded
 * Spoon already.
 */
class LazySpoonLoadingTest {

  /** Exposes which classes this loader itself has loaded. */
  private static final class IsolatedLoader extends URLClassLoader {
    IsolatedLoader(URL[] urls) {
      super(urls, ClassLoader.getPlatformClassLoader());
    }

    boolean hasLoaded(String className) {
      return findLoadedClass(className) != null;
    }
  }

  private static IsolatedLoader isolated() throws Exception {
    List<URL> urls = new ArrayList<>();
    for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
      urls.add(Path.of(entry).toUri().toURL());
    }
    return new IsolatedLoader(urls.toArray(URL[]::new));
  }

  private static Object run(ClassLoader loader, String original, String refactored)
      throws Exception {
    Class<?> requestType = loader.loadClass("reu.verifier.api.VerificationRequest");
    Object request =
        requestType
            .getMethod("ofSources", String.class, String.class)
            .invoke(null, original, refactored);
    Class<?> deadlineType = loader.loadClass("reu.verifier.api.Deadline");
    Object deadline =
        deadlineType.getMethod("after", Duration.class).invoke(null, Duration.ofSeconds(60));
    Class<?> runnerType = loader.loadClass("reu.verifier.runner.StageRunner");
    Object runner = runnerType.getMethod("discover", ClassLoader.class).invoke(null, loader);
    Method run = runnerType.getMethod("run", requestType, deadlineType);
    Object report = run.invoke(runner, request, deadline);
    return report.getClass().getMethod("provedBy").invoke(report);
  }

  @Test
  void stage0ProofDoesNotLoadSpoon() throws Exception {
    try (IsolatedLoader loader = isolated()) {
      Object provedBy = run(loader, "class A {}", "class A {}");

      assertThat(provedBy.toString()).contains("stage0/exact-text");
      assertThat(loader.hasLoaded("spoon.Launcher")).isFalse();
      assertThat(loader.hasLoaded("spoon.reflect.declaration.CtElement")).isFalse();
    }
  }

  @Test
  void spoonIsLoadedOnceStage1Runs() throws Exception {
    try (IsolatedLoader loader = isolated()) {
      Object provedBy =
          run(
              loader,
              "class A { int f(int a) { return a; } }",
              "class A { int f(int b) { return b; } }");

      assertThat(provedBy.toString()).contains("stage1/alpha-renaming");
      assertThat(loader.hasLoaded("spoon.Launcher")).isTrue();
    }
  }
}
