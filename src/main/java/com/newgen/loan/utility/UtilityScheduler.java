package com.newgen.loan.utility;

import java.time.*;
import java.util.concurrent.*;

public final class UtilityScheduler implements AutoCloseable {
  private final ScheduledThreadPoolExecutor pool = new ScheduledThreadPoolExecutor(2);
  private final Config config;
  private final ReviewUtility review;
  private final CoreDataPush core;

  public UtilityScheduler(Config config, ReviewUtility review, CoreDataPush core) {
    this.config = config;
    this.review = review;
    this.core = core;
    pool.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
  }

  @FunctionalInterface
  private interface Task {
    void run() throws Exception;
  }

  private void safe(Task task) {
    try {
      task.run();
    } catch (Exception e) {
      System.err.println("Utility failed; saved work remains retryable: " + e.getMessage());
    }
  }

  public void start() {
    long seconds = Long.parseLong(config.get("core.interval.seconds", "60"));
    if (seconds < 1) throw new IllegalArgumentException("Core interval must be positive");
    LocalTime.parse(config.get("review.time", "18:00"));
    pool.scheduleWithFixedDelay(() -> safe(() -> core.run()), 0, seconds, TimeUnit.SECONDS);
    scheduleReview();
  }

  private void scheduleReview() {
    var now = ZonedDateTime.now(config.zone());
    var next =
        now.toLocalDate()
            .atTime(LocalTime.parse(config.get("review.time", "18:00")))
            .atZone(config.zone());
    if (!next.isAfter(now)) next = next.plusDays(1);
    pool.schedule(
        () -> {
          try {
            safe(() -> review.run());
          } finally {
            if (!pool.isShutdown()) scheduleReview();
          }
        },
        Duration.between(now, next).toMillis(),
        TimeUnit.MILLISECONDS);
  }

  public void close() {
    pool.shutdown();
    try {
      if (!pool.awaitTermination(10, TimeUnit.SECONDS)) pool.shutdownNow();
    } catch (InterruptedException e) {
      pool.shutdownNow();
      Thread.currentThread().interrupt();
    }
  }
}
