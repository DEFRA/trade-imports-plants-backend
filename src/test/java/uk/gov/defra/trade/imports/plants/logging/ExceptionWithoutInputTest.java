package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ExceptionWithoutInputTest {

  @Test
  void standingInFor_shouldCarryTheFixedMessageNamingTheOriginalClass_keepItsFrames_andHaveNoCause() {
    JsonProcessingException original = quotingAName();

    ExceptionWithoutInput standIn = ExceptionWithoutInput.standingInFor(original);

    assertThat(standIn.getMessage())
        .isEqualTo(
            "Exception whose message can quote its input: " + original.getClass().getName());
    assertThat(standIn.getStackTrace()).isEqualTo(original.getStackTrace());
    assertThat(standIn.getCause()).isNull();
  }

  private static JsonProcessingException quotingAName() {
    try {
      new ObjectMapper().readTree("Alice Example is not JSON");
      throw new AssertionError("The body should not parse");
    } catch (JsonProcessingException e) {
      assertThat(e.getMessage()).contains("Alice");
      return e;
    }
  }
}
