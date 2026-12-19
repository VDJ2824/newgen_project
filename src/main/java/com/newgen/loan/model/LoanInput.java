package com.newgen.loan.model;

import java.math.BigDecimal;

public record LoanInput(
    Product product,
    String branchCode,
    String branchName,
    BigDecimal amount,
    int months,
    BigDecimal income,
    BigDecimal obligations) {}
