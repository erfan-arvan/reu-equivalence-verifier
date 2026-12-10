package reu.verifier.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class VerificationRequestTest {

  @Test
  void readsBothFilesExactly(@TempDir Path dir) throws IOException {
    Path a = Files.writeString(dir.resolve("A.java"), "class A {}\r\n// é", StandardCharsets.UTF_8);
    Path b = Files.writeString(dir.resolve("B.java"), "class B {}", StandardCharsets.UTF_8);

    VerificationRequest request = VerificationRequest.fromFiles(a, b);

    assertThat(request.originalSource()).isEqualTo("class A {}\r\n// é");
    assertThat(request.refactoredSource()).isEqualTo("class B {}");
    assertThat(request.originalFile()).isEqualTo(a);
  }

  @Test
  void rejectsInvalidUtf8(@TempDir Path dir) throws IOException {
    Path bad = Files.write(dir.resolve("Bad.java"), new byte[] {'c', (byte) 0xC3, (byte) 0x28});
    Path good = Files.writeString(dir.resolve("Good.java"), "class A {}");
    assertThatThrownBy(() -> VerificationRequest.fromFiles(bad, good))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("UTF-8");
  }

  @Test
  void missingFileIsAnIoError(@TempDir Path dir) {
    assertThatThrownBy(
            () -> VerificationRequest.fromFiles(dir.resolve("nope"), dir.resolve("nope2")))
        .isInstanceOf(IOException.class);
  }
}
