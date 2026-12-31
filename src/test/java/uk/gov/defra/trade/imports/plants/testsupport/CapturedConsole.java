package uk.gov.defra.trade.imports.plants.testsupport;

import ch.qos.logback.classic.Level;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class CapturedConsole implements AutoCloseable {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final ByteArrayOutputStream captured = new ByteArrayOutputStream();
  private final PrintStream originalOut = System.out;

  private CapturedConsole() {
    System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
  }

  public static CapturedConsole captureSystemOut() {
    return new CapturedConsole();
  }

  public static CapturedConsole captureSystemOutWhileLoggerAt(
      String loggerName, Level level, CapturedLogs.ThrowingRunnable action) throws Exception {
    CapturedConsole console = captureSystemOut();
    try (console) {
      CapturedLogs.runWithLoggerAt(loggerName, level, action);
    }
    return console;
  }

  public String text() {
    return captured.toString(StandardCharsets.UTF_8);
  }

  public List<JsonNode> jsonLines() {
    return Arrays.stream(text().split("\n"))
        .map(String::trim)
        .filter(line -> line.startsWith("{"))
        .map(CapturedConsole::parse)
        .toList();
  }

  public JsonNode firstJsonLine(Predicate<JsonNode> matches) {
    List<JsonNode> lines = jsonLines();
    return lines.stream()
        .filter(matches)
        .findFirst()
        .orElseThrow(
            () ->
                new AssertionError(
                    "None of the " + lines.size() + " captured console JSON lines matches"));
  }

  public JsonNode firstJsonLineWithMessage(String message) {
    return firstJsonLine(line -> line.path("message").asString().equals(message));
  }

  private static JsonNode parse(String line) {
    return JSON.readTree(line);
  }

  @Override
  public void close() {
    System.setOut(originalOut);
  }
}
