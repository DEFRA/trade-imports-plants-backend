package uk.gov.defra.trade.imports.plants.logging;

/**
 * Stands in for an exception whose message can quote the input it failed on. It names the original
 * exception's class, carries the original's stack frames, and has no cause and none of the original's
 * message text.
 */
public final class ExceptionWithoutInput extends RuntimeException {

  private static final String MESSAGE_PREFIX = "Exception whose message can quote its input: ";

  private final String originalType;

  private ExceptionWithoutInput(String originalType) {
    super(MESSAGE_PREFIX + originalType, null, false, true);
    this.originalType = originalType;
  }

  /**
   * The stand-in for an exception.
   *
   * @param original the exception whose message can quote its input
   * @return the stand-in, to log or to carry as another exception's cause
   */
  public static ExceptionWithoutInput standingInFor(Throwable original) {
    ExceptionWithoutInput standIn = new ExceptionWithoutInput(original.getClass().getName());
    standIn.setStackTrace(original.getStackTrace());
    return standIn;
  }

  String originalType() {
    return originalType;
  }

  @Override
  public String toString() {
    return originalType + ": " + getMessage();
  }
}
