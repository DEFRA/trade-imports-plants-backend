package uk.gov.defra.trade.imports.plants.testsupport;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

public final class EmfDocuments {

  private EmfDocuments() {}

  public static boolean isDocumentFor(JsonNode document, String metricName) {
    return document.has("_aws") && document.has(metricName);
  }

  public static String namespaceOf(JsonNode document) {
    return directiveOf(document).path("Namespace").asText();
  }

  public static String unitOf(JsonNode document) {
    return directiveOf(document).path("Metrics").path(0).path("Unit").asText();
  }

  public static List<List<String>> dimensionSetsOf(JsonNode document) {
    List<List<String>> dimensionSets = new ArrayList<>();
    directiveOf(document)
        .path("Dimensions")
        .forEach(dimensionSet -> dimensionSets.add(keysOf(dimensionSet)));
    return dimensionSets;
  }

  private static List<String> keysOf(JsonNode dimensionSet) {
    List<String> keys = new ArrayList<>();
    dimensionSet.forEach(key -> keys.add(key.asText()));
    return keys;
  }

  public static List<Double> valuesOf(JsonNode document, String metricName) {
    JsonNode values = document.path(metricName);
    if (!values.isArray()) {
      return List.of(values.asDouble());
    }
    List<Double> doubles = new ArrayList<>();
    values.forEach(value -> doubles.add(value.asDouble()));
    return doubles;
  }

  private static JsonNode directiveOf(JsonNode document) {
    return document.path("_aws").path("CloudWatchMetrics").path(0);
  }
}
