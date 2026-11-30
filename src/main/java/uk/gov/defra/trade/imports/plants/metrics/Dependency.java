package uk.gov.defra.trade.imports.plants.metrics;

import io.micrometer.core.instrument.Tag;

/** A dependency whose calls are recorded, with the value of its {@code dependency} tag. */
public enum Dependency {
  MONGODB("mongodb");

  private final String tagValue;

  Dependency(String tagValue) {
    this.tagValue = tagValue;
  }

  public String tagValue() {
    return tagValue;
  }

  /**
   * The tag that names this dependency on every meter about it.
   *
   * @return the tag keyed {@code dependency}, valued {@link #tagValue()}
   */
  public Tag tag() {
    return Tag.of("dependency", tagValue);
  }
}
