package reu.verifier.api;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * The input shared by every stage: the two files and their exact source text.
 *
 * <p>The request deliberately carries no parsed model. Each stage builds whatever representation it
 * needs (none, a Spoon model, an isolated program, ...), so cheap stages pay nothing for expensive
 * ones.
 *
 * @param originalFile path of the original method's file, for reporting
 * @param refactoredFile path of the refactored method's file, for reporting
 * @param originalSource exact text of {@code originalFile}
 * @param refactoredSource exact text of {@code refactoredFile}
 */
public record VerificationRequest(
    Path originalFile, Path refactoredFile, String originalSource, String refactoredSource) {

  public VerificationRequest {
    Objects.requireNonNull(originalFile, "originalFile");
    Objects.requireNonNull(refactoredFile, "refactoredFile");
    Objects.requireNonNull(originalSource, "originalSource");
    Objects.requireNonNull(refactoredSource, "refactoredSource");
  }

  /**
   * Reads both files as strict UTF-8.
   *
   * @throws IOException if a file cannot be read or is not valid UTF-8
   */
  public static VerificationRequest fromFiles(Path originalFile, Path refactoredFile)
      throws IOException {
    return new VerificationRequest(
        originalFile, refactoredFile, readUtf8(originalFile), readUtf8(refactoredFile));
  }

  /** Convenience for tests and in-memory callers. */
  public static VerificationRequest ofSources(String originalSource, String refactoredSource) {
    return new VerificationRequest(
        Path.of("Original.java"), Path.of("Refactored.java"), originalSource, refactoredSource);
  }

  private static String readUtf8(Path file) throws IOException {
    byte[] bytes = Files.readAllBytes(file);
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes))
          .toString();
    } catch (CharacterCodingException e) {
      throw new IOException("not valid UTF-8: " + file, e);
    }
  }
}
