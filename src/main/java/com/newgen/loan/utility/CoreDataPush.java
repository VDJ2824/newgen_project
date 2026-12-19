package com.newgen.loan.utility;

import com.newgen.loan.dao.Database;
import com.newgen.loan.dao.LoanDao;
import com.newgen.loan.model.LoanApplication;
import com.newgen.loan.model.Status;
import com.newgen.loan.service.LoanService;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

public final class CoreDataPush {
  private final Database db;
  private final LoanDao dao;
  private final Config config;
  private final LoanService loans;
  private final LoanService.FailurePoint failure;

  public CoreDataPush(Database db, LoanDao dao, Config config, LoanService loans) {
    this(db, dao, config, loans, point -> {});
  }

  public CoreDataPush(
      Database db,
      LoanDao dao,
      Config config,
      LoanService loans,
      LoanService.FailurePoint failure) {
    this.db = db;
    this.dao = dao;
    this.config = config;
    this.loans = loans;
    this.failure = failure;
  }

  public int run() throws Exception {
    long run = db.transaction(connection -> dao.startRun(connection, "CORE_PUSH", config.now()));
    int processed = 0;
    List<String> errors = new ArrayList<>();
    try {
      List<Long> applicationIds;
      try (Connection connection = db.open()) {
        applicationIds = dao.pendingCore(connection);
      }
      for (long applicationId : applicationIds) {
        try {
          if (pushApplication(applicationId)) processed++;
        } catch (Exception error) {
          errors.add("Application " + applicationId + ": " + error.getMessage());
        }
      }
    } catch (Exception error) {
      errors.add(error.toString());
    }
    final int count = processed;
    String error = errors.isEmpty() ? null : String.join("; ", errors);
    db.transaction(
        connection -> {
          dao.finishRun(
              connection, run, error == null ? "SUCCESS" : "FAILED", count, 0, error, config.now());
          return null;
        });
    if (error != null) throw new IllegalStateException(error);
    return processed;
  }

  private boolean pushApplication(long id) throws Exception {
    return db.transaction(
        connection -> {
          LoanApplication application = dao.application(connection, id, true);
          if (application.status() != Status.DISBURSED)
            return false; // Another worker completed it.
          loans.transition(
              connection,
              id,
              "CORE_PUSH_START",
              Status.DISBURSED,
              Status.CORE_BANKING_PUSH,
              "SYSTEM",
              "Push started");
          int inserted = dao.insertCore(connection, id);
          if (inserted != 1)
            throw new IllegalStateException("Missing disbursement for application " + id);
          failure.hit("core_push");
          loans.transition(
              connection,
              id,
              "CORE_PUSH_COMPLETE",
              Status.CORE_BANKING_PUSH,
              Status.EXIT,
              "SYSTEM",
              "Core record saved");
          return true;
        });
  }
}
