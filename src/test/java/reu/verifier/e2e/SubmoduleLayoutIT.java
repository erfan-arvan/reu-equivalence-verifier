package reu.verifier.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reu.verifier.testsupport.CorpusCase;
import reu.verifier.testsupport.E2eEnvironment;
import reu.verifier.testsupport.Processes;

/**
 * The verifier as the pipeline will see it: checked out as a submodule at {@code
 * modules/verification_module/} with its jar built in place, imported from the pipeline's root.
 */
class SubmoduleLayoutIT {

  private static Path pipelineWithSubmodule(Path root) throws Exception {
    Path module = Files.createDirectories(root.resolve("modules/verification_module/target"));
    Files.copy(
        E2eEnvironment.moduleDir().resolve("main.py"), module.getParent().resolve("main.py"));
    Files.copy(E2eEnvironment.verifierJar(), module.resolve("reu-verifier.jar"));
    return root;
  }

  private static Map<?, ?> runFromPipelineRoot(Path root, String importStatement) throws Exception {
    CorpusCase c =
        CorpusCase.load(CorpusCase.EQUIVALENT).stream()
            .filter(x -> x.name().equals("rename-parameters"))
            .findFirst()
            .orElseThrow();
    String script =
        String.join(
            "\n",
            "import json, sys",
            importStatement,
            "r = checkEquivalence(sys.argv[1], sys.argv[2], 60)",
            "print(json.dumps({'type': type(r).__name__, 'result': r[0], 'reason': r[1]}))");
    Processes.Result result =
        Processes.run(
            List.of(
                E2eEnvironment.python(),
                "-c",
                script,
                c.original().toString(),
                c.refactored().toString()),
            root,
            Map.of(),
            Duration.ofMinutes(2));
    assertThat(result.exitCode()).as(result.stderr()).isZero();
    return new ObjectMapper().readValue(result.stdout().strip(), Map.class);
  }

  @Test
  void importableAsAPackagePathFromThePipelineRoot(@TempDir Path dir) throws Exception {
    Map<?, ?> out =
        runFromPipelineRoot(
            pipelineWithSubmodule(dir),
            "from modules.verification_module.main import checkEquivalence");
    assertThat(out.get("type")).isEqualTo("tuple");
    assertThat(out.get("result")).isEqualTo("EQUIVALENT");
  }

  @Test
  void importableBySysPathInsertion(@TempDir Path dir) throws Exception {
    Map<?, ?> out =
        runFromPipelineRoot(
            pipelineWithSubmodule(dir),
            "sys.path.insert(0, 'modules/verification_module')\nfrom main import checkEquivalence");
    assertThat(out.get("result")).isEqualTo("EQUIVALENT");
  }

  @Test
  void findsItsJarRelativeToItselfNotTheWorkingDirectory(@TempDir Path dir) throws Exception {
    Path root = pipelineWithSubmodule(dir);
    Files.createDirectories(root.resolve("target")); // a decoy target/ in the pipeline root
    Map<?, ?> out =
        runFromPipelineRoot(root, "from modules.verification_module.main import checkEquivalence");
    assertThat(out.get("result")).isEqualTo("EQUIVALENT");
    assertThat((String) out.get("reason")).contains("stage1/alpha-renaming");
  }
}
