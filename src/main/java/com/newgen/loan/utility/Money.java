package com.newgen.loan.utility;

import java.math.*;

public final class Money {
  private Money() {}

  public static String format(BigDecimal value) {
    if (value == null) return "N/A";
    String s = value.abs().setScale(2, RoundingMode.HALF_UP).toPlainString();
    String[] parts = s.split("\\.");
    String whole = parts[0];
    if (whole.length() > 3) {
      String head = whole.substring(0, whole.length() - 3);
      whole =
          head.replaceAll("(\\d)(?=(\\d{2})+$)", "$1,") + "," + whole.substring(whole.length() - 3);
    }
    return "INR " + (value.signum() < 0 ? "-" : "") + whole + "." + parts[1];
  }
}
