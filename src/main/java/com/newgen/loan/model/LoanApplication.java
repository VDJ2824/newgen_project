package com.newgen.loan.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** A saved application snapshot. Assessment and approval fields are absent in a new draft. */
public record LoanApplication(
    long id,
    String applicationNumber,
    Customer customer,
    LoanInput input,
    Status status,
    Assessment assessment,
    LocalDateTime createdAt,
    LocalDateTime submittedAt,
    LocalDateTime decidedAt,
    String reviewerCode,
    String creditCode,
    String decisionReason,
    BigDecimal approvedAmount,
    Integer approvedTenure) {}
