package com.newgen.loan;

import static org.junit.jupiter.api.Assertions.*;

import com.newgen.loan.model.*;
import com.newgen.loan.service.*;
import com.newgen.loan.utility.*;
import java.math.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class EligibilityTest {
  @TempDir Path temp;
  private Config config;
  private EligibilityService service;

  @BeforeEach
  void setup() throws Exception {
    Path p = temp.resolve("test.properties");
    Files.writeString(p, "business.date=2026-10-26\n");
    config = new Config(p);
    service = new EligibilityService(config);
  }

  private LoanInput loan(Product p, String amount, int months, String income, String obligations) {
    return new LoanInput(
        p,
        "BR01",
        "Demo",
        new BigDecimal(amount),
        months,
        new BigDecimal(income),
        new BigDecimal(obligations));
  }

  private Assessment assess(LoanInput in) {
    return service.assess(LocalDate.of(1996, 10, 26), in);
  }

  @Test
  void workedExample() {
    var a = assess(loan(Product.PERSONAL, "100000", 12, "30000", "5000"));
    assertEquals(new BigDecimal("8884.88"), a.emi());
    assertTrue(a.eligible());
    assertEquals("46.28", a.foir().setScale(2, RoundingMode.HALF_UP).toString());
    assertFalse(assess(loan(Product.PERSONAL, "100000", 12, "30000", "7000")).eligible());
  }

  @Test
  void exactAndJustAboveFoir() {
    assertTrue(assess(loan(Product.PERSONAL, "100000", 12, "30000", "6115.12")).eligible());
    var above = assess(loan(Product.PERSONAL, "100000", 12, "30000", "6115.13"));
    assertFalse(above.eligible());
    assertEquals("50.00", above.foir().setScale(2, RoundingMode.HALF_UP).toString());
  }

  @Test
  void productBoundaries() {
    for (Product p : Product.values()) {
      String min = p == Product.PERSONAL ? "50000" : "100000",
          max = p == Product.PERSONAL ? "500000" : "1000000";
      String income = p == Product.PERSONAL ? "20000" : "15000";
      int maxMonths = p == Product.PERSONAL ? 60 : 84;
      for (String amount : List.of(min, max))
        for (int months : List.of(12, maxMonths))
          assertTrue(assess(loan(p, amount, months, "1000000", "0")).eligible());
      assertTrue(assess(loan(p, min, maxMonths, income, "0")).eligible());
      assertTrue(
          assess(
                  loan(
                      p,
                      min,
                      maxMonths,
                      new BigDecimal(income).subtract(new BigDecimal("0.01")).toString(),
                      "0"))
              .failures()
              .stream()
              .anyMatch(s -> s.contains("Minimum monthly")));
      for (String amount :
          List.of(
              new BigDecimal(min).subtract(new BigDecimal("0.01")).toString(),
              new BigDecimal(max).add(new BigDecimal("0.01")).toString()))
        assertTrue(
            assess(loan(p, amount, 12, "1000000", "0")).failures().stream()
                .anyMatch(s -> s.startsWith("Amount")));
      for (int months : List.of(11, maxMonths + 1))
        assertTrue(
            assess(loan(p, min, months, "1000000", "0")).failures().stream()
                .anyMatch(s -> s.startsWith("Tenure")));
    }
  }

  @Test
  void completedYearsAndFuture() {
    var in = loan(Product.PERSONAL, "50000", 60, "20000", "0");
    for (int age : List.of(20, 21, 60, 61))
      assertEquals(
          age == 21 || age == 60, service.assess(config.date().minusYears(age), in).eligible());
    assertFalse(service.assess(config.date().minusYears(21).plusDays(1), in).eligible());
    assertTrue(service.assess(config.date().minusYears(61).plusDays(1), in).eligible());
    assertTrue(
        service.assess(config.date().plusDays(1), in).failures().stream()
            .anyMatch(s -> s.contains("future")));
  }

  @Test
  void undefinedAndMultipleFailures() {
    var a = assess(loan(Product.PERSONAL, "-1", 0, "0", "-1"));
    assertNull(a.emi());
    assertNull(a.foir());
    assertTrue(a.failures().size() >= 5);
    var b = assess(loan(Product.PERSONAL, "100000", 12, "0", "0"));
    assertNotNull(b.emi());
    assertNull(b.foir());
  }

  @Test
  void formattingAndZeroInterestConfiguration() throws Exception {
    assertEquals("INR 1,00,000.00", Money.format(new BigDecimal("100000")));
    assertEquals("INR 12,34,56,789.12", Money.format(new BigDecimal("123456789.12")));
    assertEquals("INR -1,000.00", Money.format(new BigDecimal("-1000")));
    Path p = temp.resolve("zero.properties");
    Files.writeString(p, "business.date=2026-10-26\nPERSONAL.rate=0\n");
    var zero =
        new EligibilityService(new Config(p))
            .assess(LocalDate.of(1996, 1, 1), loan(Product.PERSONAL, "120000", 12, "30000", "0"));
    assertEquals(new BigDecimal("10000.00"), zero.emi());
  }
}
