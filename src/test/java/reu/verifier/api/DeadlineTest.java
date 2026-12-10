package reu.verifier.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DeadlineTest {

  @Test
  void zeroAndNegativeBudgetsAreAlreadyExpired() {
    assertThat(Deadline.after(Duration.ZERO).isExpired()).isTrue();
    assertThat(Deadline.after(Duration.ofSeconds(-5)).remaining()).isEqualTo(Duration.ZERO);
  }

  @Test
  void hugeBudgetsDoNotOverflow() {
    Deadline deadline = Deadline.after(Duration.ofSeconds(Long.MAX_VALUE));
    assertThat(deadline.isExpired()).isFalse();
    assertThat(deadline.remaining()).isPositive();
  }

  @Test
  void checkThrowsOnceExpired() {
    assertThatThrownBy(() -> Deadline.after(Duration.ZERO).check())
        .isInstanceOf(DeadlineExceededException.class);
  }

  @Test
  void checkThrowsWhenInterrupted() {
    Deadline deadline = Deadline.after(Duration.ofMinutes(1));
    Thread.currentThread().interrupt();
    try {
      assertThatThrownBy(deadline::check).isInstanceOf(DeadlineExceededException.class);
    } finally {
      Thread.interrupted(); // clear the flag for other tests
    }
  }
}
