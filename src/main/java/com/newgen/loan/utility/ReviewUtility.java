package com.newgen.loan.utility;

import com.newgen.loan.dao.Database;
import com.newgen.loan.dao.LoanDao;
import com.newgen.loan.model.PendingReview;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ReviewUtility {
  public record Result(int processed, int alerts, Path csv) {}

  private record ReviewBatch(List<PendingReview> applications, int alertsCreated) {
    private ReviewBatch {
      applications = List.copyOf(applications);
    }
  }

  private final Database db;
  private final LoanDao dao;
  private final Config config;

  public ReviewUtility(Database db, LoanDao dao, Config config) {
    this.db = db;
    this.dao = dao;
    this.config = config;
  }

  public synchronized Result run() throws Exception {
    long run = db.transaction(connection -> dao.startRun(connection, "REVIEW", config.now()));
    int processed = 0;
    int alerts = 0;
    try {
      ReviewBatch batch = collectPendingReviews();
      processed = batch.applications().size();
      alerts = batch.alertsCreated();
      Path csv = exportCsv(batch.applications());
      finish(run, "SUCCESS", processed, alerts, null);
      return new Result(processed, alerts, csv);
    } catch (Exception error) {
      try {
        finish(run, "FAILED", processed, alerts, error.toString());
      } catch (Exception logging) {
        error.addSuppressed(logging);
      }
      throw error;
    }
  }

  private ReviewBatch collectPendingReviews() throws Exception {
    return db.transaction(
        connection -> {
          List<PendingReview> applications = dao.pendingReviews(connection, config.date());
          int created = 0;
          for (PendingReview review : applications) {
            if (review.overdue()) {
              created +=
                  dao.createReviewAlert(connection, review.applicationId(), config.now()) == 1
                      ? 1
                      : 0;
            }
          }
          return new ReviewBatch(applications, created);
        });
  }

  private Path exportCsv(List<PendingReview> applications) throws Exception {
    StringBuilder csv =
        new StringBuilder(
            "ApplicationNumber,Customer,RequestedAmount,SubmittedAt,DaysWaiting,OverdueFlag\r\n");
    for (PendingReview review : applications) {
      String line =
          Stream.of(
                  review.applicationNumber(),
                  review.customerName(),
                  Money.format(review.requestedAmount()),
                  review.submittedAt().toString(),
                  Integer.toString(review.daysWaiting()),
                  review.overdue() ? "Yes" : "No")
              .map(ReviewUtility::escape)
              .collect(Collectors.joining(","));
      csv.append(line).append("\r\n");
    }
    Files.createDirectories(config.output());
    Path target =
        config
            .output()
            .resolve(
                "pending_reviews_"
                    + config.date().format(DateTimeFormatter.BASIC_ISO_DATE)
                    + ".csv");
    Path temporary = Files.createTempFile(config.output(), "reviews-", ".tmp");
    try {
      Files.writeString(temporary, csv, StandardCharsets.UTF_8);
      Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temporary);
    }
    return target;
  }

  private void finish(long run, String result, int processed, int alerts, String error)
      throws Exception {
    db.transaction(
        connection -> {
          dao.finishRun(connection, run, result, processed, alerts, error, config.now());
          return null;
        });
  }

  static String escape(String value) {
    // Prevent spreadsheet formula execution from user-supplied customer names.
    if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) value = "'" + value;
    return "\"" + value.replace("\"", "\"\"") + "\"";
  }
}
