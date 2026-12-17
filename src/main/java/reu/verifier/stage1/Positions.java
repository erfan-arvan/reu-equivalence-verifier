package reu.verifier.stage1;

import spoon.reflect.cu.SourcePosition;
import spoon.reflect.declaration.CtElement;

/** Source positions for messages. Rewritten code may have none; then nothing is printed. */
final class Positions {

  private Positions() {}

  /** {@code " at line N"}, or empty if the element has no valid position. */
  static String at(CtElement element) {
    SourcePosition position = element.getPosition();
    return position != null && position.isValidPosition() ? " at line " + position.getLine() : "";
  }
}
