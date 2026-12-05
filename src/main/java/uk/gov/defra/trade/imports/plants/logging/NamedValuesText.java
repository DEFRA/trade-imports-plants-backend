package uk.gov.defra.trade.imports.plants.logging;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Writes the values a log line decided on, which no mapped field holds, as the text of its {@code
 * tenant.message} field: {@code name value, name value}.
 */
public final class NamedValuesText {

  private NamedValuesText() {}

  /**
   * Joins the named values in order, leaving out one whose value is null, empty or an empty
   * collection. A collection is written as its items joined by commas.
   *
   * @param namesAndValues alternating names and values
   * @return the text, or null when no value is left to name
   */
  public static String of(Object... namesAndValues) {
    if (namesAndValues.length % 2 != 0) {
      throw new IllegalArgumentException("Each name needs a value");
    }
    List<String> named = new ArrayList<>();
    for (int i = 0; i < namesAndValues.length; i += 2) {
      String text = textOf(namesAndValues[i + 1]);
      if (!text.isEmpty()) {
        named.add(namesAndValues[i] + " " + text);
      }
    }
    return named.isEmpty() ? null : String.join(", ", named);
  }

  private static String textOf(Object value) {
    if (value == null) {
      return "";
    }
    if (value instanceof Collection<?> items) {
      return items.stream().map(String::valueOf).collect(Collectors.joining(","));
    }
    return value.toString();
  }
}
