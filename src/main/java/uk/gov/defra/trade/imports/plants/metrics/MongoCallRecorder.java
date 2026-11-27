package uk.gov.defra.trade.imports.plants.metrics;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoServerException;
import com.mongodb.event.CommandFailedEvent;
import com.mongodb.event.CommandListener;
import com.mongodb.event.CommandSucceededEvent;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.bson.BsonDocument;
import org.bson.BsonValue;
import org.springframework.stereotype.Component;

/**
 * Records every MongoDB command as an external call to {@code mongodb}, its operation the command
 * name, or {@code other} for a command outside the fixed set. A command fails when it errors with
 * anything but a duplicate key, or when its reply reports a {@code writeConcernError} or a write
 * error other than a duplicate key.
 */
@Component
@RequiredArgsConstructor
public class MongoCallRecorder implements CommandListener {

  private final ExternalCallRecorder externalCallRecorder;

  @Override
  public void commandSucceeded(CommandSucceededEvent event) {
    ExternalCall call = callOf(event.getCommandName());
    Duration elapsed = Duration.ofNanos(event.getElapsedTime(TimeUnit.NANOSECONDS));
    writeFailuresReportedBy(event.getResponse())
        .ifPresentOrElse(
            writeFailures ->
                externalCallRecorder.recordFailure(
                    call, elapsed, new MongoReplyWriteException(writeFailures)),
            () -> externalCallRecorder.recordSuccess(call, elapsed));
  }

  @Override
  public void commandFailed(CommandFailedEvent event) {
    ExternalCall call = callOf(event.getCommandName());
    Duration elapsed = Duration.ofNanos(event.getElapsedTime(TimeUnit.NANOSECONDS));
    if (isDuplicateKey(event.getThrowable())) {
      externalCallRecorder.recordSuccess(call, elapsed);
    } else {
      externalCallRecorder.recordFailure(call, elapsed, event.getThrowable());
    }
  }

  private static Optional<String> writeFailuresReportedBy(BsonDocument reply) {
    List<String> writeFailures = new ArrayList<>();
    BsonValue writeErrors = reply.get("writeErrors");
    if (writeErrors != null && writeErrors.isArray()) {
      List<String> labels =
          writeErrors.asArray().stream()
              .map(BsonValue::asDocument)
              .filter(error -> !isDuplicateKey(error.getNumber("code").intValue()))
              .map(MongoCallRecorder::errorCodeLabelOf)
              .toList();
      if (!labels.isEmpty()) {
        writeFailures.add("writeErrors " + labels);
      }
    }
    if (reply.isDocument("writeConcernError")) {
      writeFailures.add(
          "writeConcernError " + errorCodeLabelOf(reply.getDocument("writeConcernError")));
    }
    return writeFailures.isEmpty()
        ? Optional.empty()
        : Optional.of(String.join("; ", writeFailures));
  }

  private static String errorCodeLabelOf(BsonDocument error) {
    String code = String.valueOf(error.getNumber("code").intValue());
    return error.isString("codeName") ? code + " " + error.getString("codeName").getValue() : code;
  }

  private static boolean isDuplicateKey(int errorCode) {
    return ErrorCategory.fromErrorCode(errorCode) == ErrorCategory.DUPLICATE_KEY;
  }

  private static boolean isDuplicateKey(Throwable failure) {
    return failure instanceof MongoServerException serverFailure
        && isDuplicateKey(serverFailure.getCode());
  }

  private static ExternalCall callOf(String commandName) {
    Set<String> knownCommands =
        Set.of(
            "find",
            "getMore",
            "insert",
            "update",
            "delete",
            "findAndModify",
            "aggregate",
            "count",
            "distinct",
            "createIndexes",
            "listIndexes",
            "dropIndexes",
            "listCollections",
            "commitTransaction",
            "abortTransaction");
    return ExternalCall.of(Dependency.MONGODB, commandName, knownCommands);
  }
}
