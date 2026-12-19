package com.newgen.loan.service;

import com.newgen.loan.dao.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

public final class ReportService {
  private final Database db;
  private final LoanDao dao;
  private final Map<String, String> sql = new HashMap<>();

  public ReportService(Database db, LoanDao dao) throws Exception {
    this.db = db;
    this.dao = dao;
    try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/reports.sql"))) {
      String source = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      for (String block : source.split("-- name: ")) {
        int newline = block.indexOf('\n');
        if (newline < 0 || block.startsWith("--")) continue;
        sql.put(
            block.substring(0, newline).trim(),
            block.substring(newline + 1).trim().replaceFirst(";\\s*$", ""));
      }
    }
  }

  public List<Map<String, Object>> run(String name, Object... params) throws Exception {
    if (!sql.containsKey(name)) throw new IllegalArgumentException("Unknown report");
    try (var c = db.open()) {
      return dao.query(c, sql.get(name), params);
    }
  }

  public List<Map<String, Object>> disbursements(
      String period, boolean branch, LocalDate start, LocalDate end) throws Exception {
    if (!Set.of("daily", "monthly", "quarterly").contains(period) || end.isBefore(start))
      throw new IllegalArgumentException("Invalid report period/range");
    return run(
        "disbursement_" + period + (branch ? "_branch" : ""),
        start.atStartOfDay(),
        end.plusDays(1).atStartOfDay());
  }
}
