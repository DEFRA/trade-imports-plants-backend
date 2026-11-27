package uk.gov.defra.trade.imports.plants.metrics;

final class MongoReplyWriteException extends RuntimeException {

  MongoReplyWriteException(String writeFailures) {
    super(writeFailures, null, false, false);
  }
}
