package com.newgen.loan.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** The confirmation remains available after the application reaches EXIT. */
public record Disbursement(
    long applicationId,
    String applicationNumber,
    String customerName,
    BigDecimal amount,
    String reference,
    LocalDateTime disbursedAt) {}
