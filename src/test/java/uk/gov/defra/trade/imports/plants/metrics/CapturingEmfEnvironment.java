package uk.gov.defra.trade.imports.plants.metrics;

import static uk.gov.defra.trade.imports.plants.testsupport.EmfDocuments.isDocumentFor;

import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import software.amazon.cloudwatchlogs.emf.environment.Environment;
import software.amazon.cloudwatchlogs.emf.logger.MetricsLogger;
import software.amazon.cloudwatchlogs.emf.model.MetricsContext;
import software.amazon.cloudwatchlogs.emf.sinks.ISink;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class CapturingEmfEnvironment implements Environment {

  private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

  private final List<String> serialised = new ArrayList<>();

  public MetricsLogger metricsLogger() {
    return new MetricsLogger(this);
  }

  public List<JsonNode> documents() {
    return serialised.stream().map(CapturingEmfEnvironment::parse).toList();
  }

  public List<JsonNode> documentsFor(String metricName) {
    return documents().stream().filter(document -> isDocumentFor(document, metricName)).toList();
  }

  private static JsonNode parse(String document) {
    return JSON_MAPPER.readTree(document);
  }

  @Override
  public boolean probe() {
    return true;
  }

  @Override
  public String getName() {
    return "test";
  }

  @Override
  public String getType() {
    return "test";
  }

  @Override
  public String getLogGroupName() {
    return "test";
  }

  @Override
  public void configureContext(MetricsContext context) {
    // Adds no environment properties.
  }

  @Override
  public ISink getSink() {
    return new ISink() {
      @Override
      public void accept(MetricsContext context) {
        try {
          serialised.addAll(context.serialize());
        } catch (JsonProcessingException e) {
          throw new IllegalStateException(e);
        }
      }

      @Override
      public CompletableFuture<Void> shutdown() {
        return CompletableFuture.completedFuture(null);
      }
    };
  }
}
