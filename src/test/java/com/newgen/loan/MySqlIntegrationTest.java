package com.newgen.loan;

import static org.junit.jupiter.api.Assertions.*;

import com.newgen.loan.dao.*;
import com.newgen.loan.model.*;
import com.newgen.loan.service.*;
import com.newgen.loan.utility.*;
import java.math.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;

/**
 * Uses a dedicated empty MySQL schema whose name contains loan_test. Never resets existing data.
 */
class MySqlIntegrationTest {
  static Database db;
  static Config config;
  static LoanDao dao;
  static LoanService loans;
  static Path temp;
  static final AtomicLong mobile = new AtomicLong(9100000000L);

  @BeforeAll
  static void setup() throws Exception {
    String url = System.getenv("LOAN_TEST_URL");
    Assumptions.assumeTrue(url != null, "Set LOAN_TEST_URL for actual MySQL verification");
    if (!url.matches("jdbc:mysql://[^/]+/loan_test[a-zA-Z0-9_]*(\\?.*)?"))
      throw new IllegalArgumentException("Use a dedicated loan_test schema");
    for (String key : List.of("LOAN_DB_URL", "LOAN_DB_USER", "LOAN_DB_PASSWORD"))
      if (System.getenv(key) != null)
        throw new IllegalStateException("Unset " + key + " before running isolated tests");
    temp = Files.createTempDirectory("loan-integration-");
    Properties p = new Properties();
    p.setProperty("db.url", url);
    p.setProperty("db.user", System.getenv().getOrDefault("LOAN_TEST_USER", "root"));
    p.setProperty("db.password", System.getenv().getOrDefault("LOAN_TEST_PASSWORD", ""));
    p.setProperty("business.date", "2026-10-26");
    p.setProperty("output.dir", temp.resolve("output").toString());
    Path path = temp.resolve("config.properties");
    try (var out = Files.newOutputStream(path)) {
      p.store(out, "test only");
    }
    config = new Config(path);
    db = new Database(config);
    dao = new LoanDao();
    loans = new LoanService(db, dao, config);
    try (var c = db.open()) {
      String schema = Files.readString(Path.of("schema.sql")).replaceAll("(?m)^--.*$", "");
      for (String sql : schema.split(";")) if (!sql.isBlank()) dao.update(c, sql);
    }
  }

  long customer() throws Exception {
    return loans.createCustomer(
        "Fictional Demo",
        LocalDate.of(1996, 10, 26),
        "" + mobile.incrementAndGet(),
        "123 Fictional Lane",
        "TEST_ID",
        "FICTIONAL-123");
  }

  LoanInput input() {
    return new LoanInput(
        Product.PERSONAL,
        "BR01",
        "Demo Branch",
        new BigDecimal("100000"),
        12,
        new BigDecimal("30000"),
        new BigDecimal("5000"));
  }

  long draft() throws Exception {
    return loans.createDraft(customer(), input(), "OP1");
  }

  long approved() throws Exception {
    long id = draft();
    loans.submit(id, "OP1");
    loans.approveReview(id, "REV1");
    loans.approveCredit(id, "CREDIT1");
    return id;
  }

  String status(long id) throws Exception {
    return loans.details(id).status().name();
  }

  long count(String table, long id) throws Exception {
    try (var c = db.open()) {
      return ((Number)
              dao.query(c, "SELECT COUNT(*) AS n FROM " + table + " WHERE application_id=?", id)
                  .get(0)
                  .get("n"))
          .longValue();
    }
  }

  @Test
  void happyPathAndRestart() throws Exception {
    long id = approved();
    Path form = new FormService(loans, config).generate(id);
    assertTrue(Files.readString(form).contains("CREDIT1"));
    assertEquals(form, new FormService(loans, config).generate(id));
    loans.disburse(id, "HAPPY-" + id, "OP1");
    // New service instances discover pending work entirely from persisted database data.
    Database restarted = new Database(config);
    LoanService fresh = new LoanService(restarted, new LoanDao(), config);
    new CoreDataPush(restarted, new LoanDao(), config, fresh).run();
    assertEquals("EXIT", status(id));
    assertEquals(1, count("NG_CORE_BANKING", id));
    assertEquals(new BigDecimal("100000.00"), fresh.disbursement(id).amount());
    new CoreDataPush(db, dao, config, loans).run();
    assertEquals(1, count("NG_CORE_BANKING", id));
    var history = loans.history(id);
    assertEquals(
        List.of(
            "DRAFT",
            "UNDER_REVIEW",
            "CREDIT_APPROVAL",
            "APPROVED",
            "DISBURSED",
            "CORE_BANKING_PUSH",
            "EXIT"),
        history.stream().map(r -> r.get("new_status").toString()).toList());
    assertThrows(Exception.class, () -> loans.edit(id, input(), "OP1"));
  }

  @Test
  void duplicateCustomerActiveAndConcurrentDraft() throws Exception {
    String m = "" + mobile.incrementAndGet();
    loans.createCustomer("Demo", LocalDate.of(1990, 1, 1), m, "Address", "TEST", "K1");
    assertThrows(
        Exception.class,
        () -> loans.createCustomer("Demo", LocalDate.of(1990, 1, 1), m, "Address", "TEST", "K2"));
    assertThrows(
        Exception.class,
        () ->
            loans.createCustomer(
                "Demo", config.date().plusDays(1), "1234567890", "Address", "TEST", "K2"));
    assertThrows(
        Exception.class,
        () ->
            loans.createCustomer("Demo", LocalDate.of(1990, 1, 1), "123", "Address", "TEST", "K2"));
    long cid = customer();
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    Callable<Boolean> task =
        () -> {
          start.await();
          try {
            loans.createDraft(cid, input(), "OP1");
            return true;
          } catch (Exception e) {
            return false;
          }
        };
    try {
      var a = pool.submit(task);
      var b = pool.submit(task);
      start.countDown();
      assertNotEquals(a.get(), b.get());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void rejectionAndInvalidTransitions() throws Exception {
    long id = draft();
    assertThrows(
        Exception.class,
        () ->
            db.transaction(
                c -> {
                  loans.transition(c, id, "INVALID", Status.DRAFT, Status.EXIT, "OP1", "Invalid");
                  return null;
                }));
    assertThrows(Exception.class, () -> loans.disburse(id, "INVALID", "OP1"));
    assertThrows(Exception.class, () -> loans.approveReview(id, "REV1"));
    loans.submit(id, "OP1");
    assertThrows(Exception.class, () -> loans.submit(id, "OP1"));
    assertThrows(Exception.class, () -> loans.edit(id, input(), "OP1"));
    assertThrows(Exception.class, () -> loans.rejectReview(id, "  ", "REV1"));
    loans.approveReview(id, "REV1");
    long cid = loans.details(id).customer().id();
    assertThrows(Exception.class, () -> loans.createDraft(cid, input(), "OP1"));
    assertThrows(Exception.class, () -> loans.rejectCredit(id, "", "CR1"));
    loans.rejectCredit(id, "Risk policy", "CR1");
    assertEquals("REJECTED", status(id));
    assertThrows(Exception.class, () -> loans.edit(id, input(), "OP1"));
    loans.createDraft(cid, input(), "OP1");
  }

  @Test
  void allEligibilityFailuresAndTwoAtomicTransitions() throws Exception {
    var bad =
        new LoanInput(
            Product.EDUCATION,
            "BR02",
            "Test",
            BigDecimal.ZERO,
            0,
            BigDecimal.ZERO,
            new BigDecimal("-1"));
    long id = loans.createDraft(customer(), bad, "OP1");
    var assessment = loans.submit(id, "OP1");
    assertFalse(assessment.eligible());
    assertNull(assessment.emi());
    assertNull(assessment.foir());
    assertEquals("REJECTED", status(id));
    assertEquals(3, loans.history(id).size());
    assertTrue(assessment.failures().size() >= 5);
    LoanApplication saved = loans.details(id);
    assertEquals(assessment.failures(), saved.assessment().failures());
    assertFalse(saved.assessment().eligible());
    assertNull(saved.assessment().emi());
    assertNull(saved.assessment().foir());
  }

  @Test
  void disbursementIntegrityAndConcurrentAttempt() throws Exception {
    long a = approved(), b = approved();
    String ref = "UNIQUE-" + a;
    loans.disburse(a, ref, "OP1");
    assertThrows(Exception.class, () -> loans.disburse(a, "OTHER-" + a, "OP1"));
    assertThrows(Exception.class, () -> loans.disburse(b, ref, "OP1"));
    assertEquals("APPROVED", status(b));
    assertEquals(0, count("disbursement", b));
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    Callable<Boolean> task =
        () -> {
          start.await();
          try {
            loans.disburse(b, "CONCURRENT-" + UUID.randomUUID(), "OP1");
            return true;
          } catch (Exception e) {
            return false;
          }
        };
    try {
      var one = pool.submit(task);
      var two = pool.submit(task);
      start.countDown();
      assertNotEquals(one.get(), two.get());
      assertEquals(1, count("disbursement", b));
    } finally {
      pool.shutdownNow();
    }
    long cid = loans.details(a).customer().id();
    loans.createDraft(cid, input(), "OP1");
  }

  @Test
  void controlledFailuresRollbackAllWrites() throws Exception {
    LoanService failing =
        new LoanService(
            db,
            dao,
            config,
            p -> {
              throw new java.sql.SQLException("Controlled test failure");
            });
    long draft = draft();
    assertThrows(Exception.class, () -> failing.submit(draft, "OP1"));
    assertEquals("DRAFT", status(draft));
    assertNull(loans.details(draft).submittedAt());
    assertEquals(1, loans.history(draft).size());
    loans.submit(draft, "OP1");
    assertThrows(Exception.class, () -> failing.approveReview(draft, "REV1"));
    assertEquals("UNDER_REVIEW", status(draft));
    assertEquals(2, loans.history(draft).size());
    long id = approved();
    long before = loans.history(id).size();
    assertThrows(Exception.class, () -> failing.disburse(id, "ROLLBACK-" + id, "OP1"));
    assertEquals("APPROVED", status(id));
    assertEquals(0, count("disbursement", id));
    assertEquals(before, loans.history(id).size());
  }

  @Test
  void reviewCalendarDaysCsvAndRepeat() throws Exception {
    long two = draft(), three = draft();
    loans.submit(two, "OP1");
    loans.submit(three, "OP1");
    db.transaction(
        c -> {
          dao.update(
              c,
              "UPDATE loan_application SET submitted_at=? WHERE application_id=?",
              config.date().minusDays(2).atTime(0, 1),
              two);
          dao.update(
              c,
              "UPDATE loan_application SET submitted_at=? WHERE application_id=?",
              config.date().minusDays(3).atTime(23, 59),
              three);
          return null;
        });
    var utility = new ReviewUtility(db, dao, config);
    var first = utility.run();
    assertTrue(Files.readString(first.csv()).contains("OverdueFlag"));
    assertEquals(0, count("system_alert", two));
    assertEquals(1, count("system_alert", three));
    assertEquals(0, utility.run().alerts());
    assertEquals("UNDER_REVIEW", status(three));
    assertTrue(Files.readString(first.csv()).contains("\"Yes\""));
    assertTrue(Files.readString(first.csv()).contains("\"No\""));
  }

  @Test
  void failedCorePushRetryAndConcurrentRepeat() throws Exception {
    long id = approved();
    loans.disburse(id, "CORE-" + id, "OP1");
    long before = loans.history(id).size();
    var failed =
        new CoreDataPush(
            db,
            dao,
            config,
            loans,
            p -> {
              throw new java.sql.SQLException("Controlled core failure");
            });
    assertThrows(Exception.class, failed::run);
    assertEquals("DISBURSED", status(id));
    assertEquals(0, count("NG_CORE_BANKING", id));
    assertEquals(before, loans.history(id).size());
    var core = new CoreDataPush(db, dao, config, loans);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    try {
      var one = pool.submit(() -> core.run());
      var two = pool.submit(() -> core.run());
      one.get();
      two.get();
    } finally {
      pool.shutdownNow();
    }
    assertEquals("EXIT", status(id));
    assertEquals(1, count("NG_CORE_BANKING", id));
    core.run();
    assertEquals(1, count("NG_CORE_BANKING", id));
  }

  @Test
  void allReportsExecute() throws Exception {
    var reports = new ReportService(db, dao);
    reports.run("register", null, null, null, null);
    reports.run("pipeline_status");
    reports.run("pipeline_branch");
    reports.run("overdue", config.date(), config.date());
    reports.run("no_disbursement");
    reports.run("repeat");
    for (String p : List.of("daily", "monthly", "quarterly"))
      for (boolean branch : List.of(false, true))
        reports.disbursements(p, branch, config.date().minusDays(10), config.date());
  }

  @Test
  void formWriteFailureLeavesApprovalRegenerable() throws Exception {
    long id = approved();
    Path blocker = temp.resolve("not-a-directory");
    Files.writeString(blocker, "blocked");
    Path p = temp.resolve("blocked.properties");
    Files.writeString(p, "output.dir=" + blocker + "\n");
    assertThrows(Exception.class, () -> new FormService(loans, new Config(p)).generate(id));
    assertEquals("APPROVED", status(id));
    assertTrue(Files.exists(new FormService(loans, config).generate(id)));
  }

  @Test
  void reportResultsAcrossAllCustomerApplications() throws Exception {
    long cid = customer();
    long a = loans.createDraft(cid, input(), "OP1");
    loans.submit(a, "OP1");
    loans.rejectReview(a, "Demo rejection", "REV1");
    long b = loans.createDraft(cid, input(), "OP1");
    var reports = new ReportService(db, dao);
    assertEquals(
        1,
        reports.run("no_disbursement").stream()
            .filter(r -> ((Number) r.get("customer_id")).longValue() == cid)
            .count());
    var repeat =
        reports.run("repeat").stream()
            .filter(r -> ((Number) r.get("customer_id")).longValue() == cid)
            .findFirst()
            .orElseThrow();
    assertEquals(2, ((Number) repeat.get("application_count")).intValue());
    assertEquals(new BigDecimal("200000.00"), repeat.get("total_requested"));
    loans.submit(b, "OP1");
    loans.approveReview(b, "REV1");
    loans.approveCredit(b, "CR1");
    loans.disburse(b, "REPORT-" + b, "OP1");
    assertEquals(
        0,
        reports.run("no_disbursement").stream()
            .filter(r -> ((Number) r.get("customer_id")).longValue() == cid)
            .count());
    for (String period : List.of("daily", "monthly", "quarterly")) {
      var rows = reports.disbursements(period, true, config.date(), config.date());
      assertFalse(rows.isEmpty());
      assertTrue(rows.stream().anyMatch(r -> r.get("branch_code").equals("BR01")));
    }
  }

  @Test
  void actualSchedulerRunsReviewAndRecoversCoreFailure() throws Exception {
    long review = draft();
    loans.submit(review, "OP1");
    db.transaction(
        c -> {
          dao.update(
              c,
              "UPDATE loan_application SET submitted_at=? WHERE application_id=?",
              config.date().minusDays(3).atStartOfDay(),
              review);
          return null;
        });
    long id = approved();
    loans.disburse(id, "SCHEDULED-" + id, "OP1");
    Properties p = new Properties();
    p.setProperty("business.zone", config.zone().toString());
    p.setProperty("business.date", config.date().toString());
    p.setProperty("review.time", LocalTime.now(config.zone()).plusSeconds(2).toString());
    p.setProperty("core.interval.seconds", "1");
    p.setProperty("output.dir", temp.resolve("scheduled").toString());
    Path path = temp.resolve("scheduler.properties");
    try (var out = Files.newOutputStream(path)) {
      p.store(out, "scheduler test");
    }
    Config scheduled = new Config(path);
    java.util.concurrent.atomic.AtomicBoolean failOnce =
        new java.util.concurrent.atomic.AtomicBoolean(true);
    CoreDataPush core =
        new CoreDataPush(
            db,
            dao,
            scheduled,
            loans,
            point -> {
              if (failOnce.getAndSet(false))
                throw new java.sql.SQLException("Controlled scheduled failure");
            });
    long begin = System.nanoTime();
    try (var scheduler =
        new UtilityScheduler(scheduled, new ReviewUtility(db, dao, scheduled), core)) {
      scheduler.start();
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
      while (System.nanoTime() < deadline
          && (!status(id).equals("EXIT") || count("system_alert", review) == 0)) Thread.sleep(100);
      assertEquals("EXIT", status(id));
      assertEquals(1, count("NG_CORE_BANKING", id));
      assertEquals(1, count("system_alert", review));
      assertTrue(Files.exists(temp.resolve("scheduled/pending_reviews_20261026.csv")));
      assertFalse(failOnce.get());
    }
    assertTrue(
        System.nanoTime() - begin < TimeUnit.SECONDS.toNanos(10),
        "Shutdown should cancel the next daily task promptly");
  }

  @Test
  void typedModelsRoundTripDraftAndAssessment() throws Exception {
    long customerId = customer();
    Customer customer = loans.search("customer_id", Long.toString(customerId)).get(0);
    assertEquals(customerId, customer.id());
    assertEquals(LocalDate.of(1996, 10, 26), customer.dateOfBirth());
    assertEquals("123 Fictional Lane", customer.address());
    assertEquals("TEST_ID", customer.kycType());
    assertEquals("FICTIONAL-123", customer.kycNumber());
    assertEquals(customer, loans.search("mobile", customer.mobile()).get(0));
    assertTrue(loans.search("name", customer.name()).contains(customer));

    long id = loans.createDraft(customerId, input(), "TYPED1");
    LoanApplication draft = loans.details(id);
    assertEquals(customer, draft.customer());
    assertEquals(Status.DRAFT, draft.status());
    assertEquals(new BigDecimal("100000.00"), draft.input().amount());
    assertEquals(config.date(), draft.createdAt().toLocalDate());
    assertNull(draft.assessment());
    assertNull(draft.submittedAt());
    assertNull(draft.decidedAt());
    assertNull(draft.approvedAmount());
    assertNull(draft.approvedTenure());

    LoanInput education =
        new LoanInput(
            Product.EDUCATION,
            "ED01",
            "Education Branch",
            new BigDecimal("100000"),
            84,
            new BigDecimal("15000"),
            BigDecimal.ZERO);
    loans.edit(id, education, "TYPED1");
    Assessment submitted = loans.submit(id, "TYPED1");
    LoanApplication saved = loans.details(id);
    assertEquals(Product.EDUCATION, saved.input().product());
    assertEquals("ED01", saved.input().branchCode());
    assertEquals(84, saved.input().months());
    assertEquals(new BigDecimal("15000.00"), saved.input().income());
    assertEquals(Status.UNDER_REVIEW, saved.status());
    assertEquals(submitted.emi(), saved.assessment().emi());
    assertEquals(submitted.foir(), saved.assessment().foir());
    assertEquals(0, new BigDecimal("10").compareTo(saved.assessment().rate()));
    assertEquals(30, saved.assessment().age());
    assertTrue(saved.assessment().eligible());
    assertEquals(List.of(), saved.assessment().failures());
    assertEquals(config.date(), saved.submittedAt().toLocalDate());
    assertEquals(Status.DRAFT, draft.status()); // A previously returned snapshot is unchanged.
  }

  @Test
  void namedDecisionsPreserveTermsAndSeparateAuditEntries() throws Exception {
    long id = draft();
    loans.submit(id, "OP1");
    assertEquals(Status.CREDIT_APPROVAL, loans.approveReview(id, "REVIEW_TYPED"));
    LoanApplication reviewed = loans.details(id);
    assertEquals("REVIEW_TYPED", reviewed.reviewerCode());
    assertNull(reviewed.creditCode());
    assertNull(reviewed.approvedAmount());
    assertEquals(Status.APPROVED, loans.approveCredit(id, "CREDIT_TYPED"));
    LoanApplication approved = loans.details(id);
    assertEquals(approved.input().amount(), approved.approvedAmount());
    assertEquals(approved.input().months(), approved.approvedTenure().intValue());
    assertEquals("CREDIT_TYPED", approved.creditCode());
    assertEquals("REVIEW_TYPED", approved.reviewerCode());
    assertEquals(config.date(), approved.decidedAt().toLocalDate());
    assertEquals(
        List.of("CREATE", "SUBMIT", "REVIEW_DECISION", "CREDIT_DECISION"),
        loans.history(id).stream().map(row -> row.get("action")).toList());

    long rejected = draft();
    loans.submit(rejected, "OP1");
    assertEquals(Status.REJECTED, loans.rejectReview(rejected, "  Applicant withdrew  ", "REV1"));
    assertEquals("Applicant withdrew", loans.details(rejected).decisionReason());
  }
}
