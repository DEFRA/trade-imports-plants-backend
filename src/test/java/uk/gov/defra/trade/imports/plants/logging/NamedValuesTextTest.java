package uk.gov.defra.trade.imports.plants.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class NamedValuesTextTest {

  @Test
  void of_shouldJoinEachNameAndValueInOrder() {
    assertThat(NamedValuesText.of("version", 3L, "correlationId", "c-1"))
        .isEqualTo("version 3, correlationId c-1");
  }

  @Test
  void of_shouldLeaveOutAValueThatIsNullOrEmpty() {
    assertThat(NamedValuesText.of("version", null, "sort", "", "page", 2)).isEqualTo("page 2");
  }

  @Test
  void of_shouldReturnNull_whenNoValueIsLeftToName() {
    assertThat(NamedValuesText.of("version", null)).isNull();
  }

  @Test
  void of_shouldJoinTheItemsOfACollectionWithCommasAndNoSpace() {
    assertThat(NamedValuesText.of("referenceNumbers", List.of("A", "B")))
        .isEqualTo("referenceNumbers A,B");
  }

  @Test
  void of_shouldLeaveOutAnEmptyCollectionAsItDoesAnOmittedValue() {
    assertThat(NamedValuesText.of("referenceNumbers", List.of(), "page", 2))
        .isEqualTo(NamedValuesText.of("page", 2));
    assertThat(NamedValuesText.of("referenceNumbers", List.of())).isNull();
  }

  @Test
  void of_shouldRefuseANameWithNoValue() {
    assertThatThrownBy(() -> NamedValuesText.of("version"))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
