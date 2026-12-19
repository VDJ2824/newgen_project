package com.newgen.loan.service;

import com.newgen.loan.model.*;
import com.newgen.loan.utility.Config;
import com.newgen.loan.utility.Money;
import java.math.*;
import java.time.*;
import java.util.*;

public final class EligibilityService {
  private static final MathContext MC = MathContext.DECIMAL128;
  private final Config config;

  public EligibilityService(Config config) {
    this.config = config;
  }

  private BigDecimal value(Product p, String key, String fallback) {
    return new BigDecimal(config.get(p + "." + key, fallback));
  }

  public Assessment assess(LocalDate dob, LoanInput in) {
    Product p = in.product();
    boolean personal = p == Product.PERSONAL;
    BigDecimal min = value(p, "min.amount", personal ? "50000" : "100000");
    BigDecimal max = value(p, "max.amount", personal ? "500000" : "1000000");
    int minMonths = value(p, "min.months", "12").intValueExact();
    int maxMonths = value(p, "max.months", personal ? "60" : "84").intValueExact();
    BigDecimal minIncome = value(p, "min.income", personal ? "20000" : "15000");
    BigDecimal rate = value(p, "rate", personal ? "12" : "10");
    if (min.signum() <= 0
        || max.compareTo(min) < 0
        || minMonths < 1
        || maxMonths < minMonths
        || maxMonths > 1200
        || minIncome.signum() <= 0
        || rate.signum() < 0
        || rate.compareTo(new BigDecimal("100")) > 0
        || rate.scale() > 6)
      throw new IllegalArgumentException("Invalid product configuration: " + p);
    List<String> failed = new ArrayList<>();
    int age = Period.between(dob, config.date()).getYears();
    if (dob.isAfter(config.date())) failed.add("DOB must not be in the future");
    if (age < 21 || age > 60) failed.add("Age must be 21 through 60 completed years");
    if (in.amount().compareTo(min) < 0 || in.amount().compareTo(max) > 0)
      failed.add("Amount must be " + Money.format(min) + " through " + Money.format(max));
    if (in.months() < minMonths || in.months() > maxMonths)
      failed.add("Tenure must be " + minMonths + " through " + maxMonths + " whole months");
    if (in.income().signum() <= 0) failed.add("Income must be positive");
    if (in.income().compareTo(minIncome) < 0)
      failed.add("Minimum monthly income is " + Money.format(minIncome));
    if (in.obligations().signum() < 0) failed.add("Obligations must be nonnegative");
    BigDecimal emi = null, foir = null;
    if (in.amount().signum() > 0 && in.months() > 0 && in.months() <= 1200) {
      BigDecimal r = rate.divide(new BigDecimal("1200"), MC);
      if (r.signum() == 0)
        emi = in.amount().divide(BigDecimal.valueOf(in.months()), 2, RoundingMode.HALF_UP);
      else {
        BigDecimal power = BigDecimal.ONE.add(r, MC).pow(in.months(), MC);
        emi =
            in.amount()
                .multiply(r, MC)
                .multiply(power, MC)
                .divide(power.subtract(BigDecimal.ONE, MC), MC)
                .setScale(2, RoundingMode.HALF_UP);
      }
      if (in.income().signum() > 0 && in.obligations().signum() >= 0) {
        BigDecimal numerator = in.obligations().add(emi).multiply(new BigDecimal("100"));
        // Exact cross-multiplication decides the inclusive threshold, before any division rounding.
        if (numerator.compareTo(in.income().multiply(new BigDecimal("50"))) > 0)
          failed.add("FOIR exceeds 50%");
        foir = numerator.divide(in.income(), 20, RoundingMode.HALF_UP);
      }
    }
    return new Assessment(rate, emi, foir, age, failed);
  }
}
