package com.newgen.loan.model;

import java.math.BigDecimal;
import java.util.List;

public record Assessment(
    BigDecimal rate, BigDecimal emi, BigDecimal foir, int age, List<String> failures) {
  public Assessment {
    failures = List.copyOf(failures);
  }

  public boolean eligible() {
    return failures.isEmpty();
  }
}
