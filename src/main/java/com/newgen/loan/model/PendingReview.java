package com.newgen.loan.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A review queue row with calendar-date ageing calculated by MySQL. */
public record PendingReview(
    long applicationId,
    String applicationNumber,
    String customerName,
    BigDecimal requestedAmount,
    LocalDateTime submittedAt,
    int daysWaiting) {
  public boolean overdue() {
    return daysWaiting > 2;
  }
}
