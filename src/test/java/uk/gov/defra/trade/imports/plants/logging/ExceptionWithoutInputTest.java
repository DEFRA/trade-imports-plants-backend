package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class ExceptionWithoutInputTest {

  @Test
  void standingInFor_shouldCarryTheFixedMessageNamingTheOriginalClass_keepItsFrames_andHaveNoCause() {
    JacksonException original = quotingAName();

    ExceptionWithoutInput standIn = ExceptionWithoutInput.standingInFor(original);

    assertThat(standIn.getMessage())
        .isEqualTo(
            "Exception whose message can quote its input: " + original.getClass().getName());
    assertThat(standIn.getStackTrace()).isEqualTo(original.getStackTrace());
    assertThat(standIn.getCause()).isNull();
  }

  private static JacksonException quotingAName() {
    try {
      JsonMapper.builder().build().readTree("Alice Example is not JSON");
      throw new AssertionError("The body should not parse");
    } catch (JacksonException e) {
      assertThat(e.getMessage()).contains("Alice");
      return e;
    }
  }
}
