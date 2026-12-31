package uk.gov.defra.trade.imports.plants.testsupport;

import java.util.Map;
import org.skyscreamer.jsonassert.Customization;
import org.skyscreamer.jsonassert.JSONCompareMode;
import org.skyscreamer.jsonassert.RegularExpressionValueMatcher;
import org.skyscreamer.jsonassert.comparator.CustomComparator;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonComparator;

public final class JsonBodies {

  private JsonBodies() {}

  public static JsonComparator strictExceptFieldMatching(String field, String pattern) {
    return strictExceptFieldsMatching(Map.of(field, pattern));
  }

  public static JsonComparator strictExceptFieldsMatching(Map<String, String> patternsByField) {
    Customization[] customizations = patternsByField.entrySet().stream()
        .map(entry -> new Customization(entry.getKey(), new RegularExpressionValueMatcher<>(entry.getValue())))
        .toArray(Customization[]::new);
    return JsonAssert.comparator(new CustomComparator(JSONCompareMode.STRICT, customizations));
  }
}
