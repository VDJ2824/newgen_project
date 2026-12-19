package com.newgen.loan.service;

import com.newgen.loan.dao.*;
import com.newgen.loan.model.*;
import com.newgen.loan.utility.*;
import java.math.*;
import java.sql.*;
import java.time.*;
import java.util.*;

public final class LoanService {
  private final Database db;
  private final LoanDao dao;
  private final Config config;
  private final EligibilityService eligibility;

  @FunctionalInterface
  public interface FailurePoint {
    void hit(String point) throws Exception;
  }

  private final FailurePoint failure;

  public LoanService(Database db, LoanDao dao, Config config) {
    this(db, dao, config, point -> {});
  }

  /** Explicit test seam; production never enables fault injection. */
  public LoanService(Database db, LoanDao dao, Config config, FailurePoint failure) {
    this.db = db;
    this.dao = dao;
    this.config = config;
    this.eligibility = new EligibilityService(config);
    this.failure = failure;
  }

  public static String required(String text, String label) {
    if (text == null || text.isBlank()) throw new IllegalArgumentException(label + " is required");
    return text.trim();
  }

  private void validate(LoanInput in) {
    Objects.requireNonNull(in.product());
    required(in.branchCode(), "Branch code");
    required(in.branchName(), "Branch name");
    for (BigDecimal n : List.of(in.amount(), in.income(), in.obligations())) {
      n.setScale(2, RoundingMode.UNNECESSARY);
      if (n.abs().compareTo(new BigDecimal("9999999999999.99")) > 0)
        throw new IllegalArgumentException("Money exceeds database precision");
    }
  }

  public long createCustomer(
      String name, LocalDate dob, String mobile, String address, String kycType, String kycNumber)
      throws Exception {
    required(name, "Name");
    required(address, "Address");
    required(kycType, "KYC type");
    required(kycNumber, "KYC number");
    if (!mobile.matches("[0-9]{10}"))
      throw new IllegalArgumentException("Mobile must have exactly 10 digits");
    if (dob.isAfter(config.date()))
      throw new IllegalArgumentException("DOB cannot be in the future");
    return db.transaction(
        c ->
            dao.createCustomer(
                c, name.trim(), dob, mobile, address.trim(), kycType.trim(), kycNumber.trim()));
  }

  public List<Customer> search(String field, String term) throws Exception {
    if (!Set.of("customer_id", "name", "mobile").contains(field))
      throw new IllegalArgumentException("Invalid search field");
    try (var c = db.open()) {
      return dao.searchCustomers(c, field, term);
    }
  }

  public long createDraft(long customerId, LoanInput in, String user) throws Exception {
    validate(in);
    required(user, "User code");
    return db.transaction(
        c -> {
          dao.customer(c, customerId);
          long id = dao.createDraft(c, "NG-" + UUID.randomUUID(), customerId, in, config.now());
          dao.history(c, id, "CREATE", null, "DRAFT", user, config.now(), "Draft captured");
          return id;
        });
  }

  private void expect(LoanApplication application, Status expected) {
    if (application.status() != expected)
      throw new IllegalStateException("Expected " + expected + "; found " + application.status());
  }

  public void edit(long id, LoanInput in, String user) throws Exception {
    validate(in);
    required(user, "User code");
    db.transaction(
        c -> {
          LoanApplication application = dao.application(c, id, true);
          expect(application, Status.DRAFT);
          dao.editDraft(c, id, in);
          dao.history(c, id, "EDIT", "DRAFT", "DRAFT", user, config.now(), "Draft inputs updated");
          return null;
        });
  }

  public Assessment submit(long id, String user) throws Exception {
    required(user, "User code");
    return db.transaction(
        c -> {
          LoanApplication application = dao.application(c, id, true);
          expect(application, Status.DRAFT);
          Customer customer = application.customer();
          Assessment result = eligibility.assess(customer.dateOfBirth(), application.input());
          dao.saveAssessment(c, id, result, config.now());
          transition(
              c, id, "SUBMIT", Status.DRAFT, Status.UNDER_REVIEW, user, "Eligibility recorded");
          if (!result.eligible()) {
            dao.saveRejection(c, id, String.join("; ", result.failures()), config.now());
            transition(
                c,
                id,
                "AUTO_REJECT",
                Status.UNDER_REVIEW,
                Status.REJECTED,
                "SYSTEM",
                String.join("; ", result.failures()));
          }
          failure.hit("submission");
          return result;
        });
  }

  public Status approveReview(long id, String user) throws Exception {
    return applyDecision(id, Status.UNDER_REVIEW, Status.CREDIT_APPROVAL, "Approved", user);
  }

  public Status rejectReview(long id, String reason, String user) throws Exception {
    return applyDecision(id, Status.UNDER_REVIEW, Status.REJECTED, reason, user);
  }

  public Status approveCredit(long id, String user) throws Exception {
    return applyDecision(id, Status.CREDIT_APPROVAL, Status.APPROVED, "Approved", user);
  }

  public Status rejectCredit(long id, String reason, String user) throws Exception {
    return applyDecision(id, Status.CREDIT_APPROVAL, Status.REJECTED, reason, user);
  }

  private Status applyDecision(long id, Status expected, Status next, String reason, String user)
      throws Exception {
    required(user, "User code");
    String remarks = next == Status.REJECTED ? required(reason, "Rejection reason") : "Approved";
    return db.transaction(
        c -> {
          LoanApplication application = dao.application(c, id, true);
          expect(application, expected);
          dao.saveDecision(c, id, expected, remarks, user, config.now());
          if (next == Status.APPROVED) dao.saveApproval(c, id);
          String action =
              expected == Status.CREDIT_APPROVAL ? "CREDIT_DECISION" : "REVIEW_DECISION";
          transition(c, id, action, expected, next, user, remarks);
          failure.hit("decision");
          return next;
        });
  }

  public Disbursement disburse(long id, String reference, String user) throws Exception {
    reference = required(reference, "Reference");
    required(user, "User code");
    final String ref = reference;
    return db.transaction(
        c -> {
          LoanApplication application = dao.application(c, id, true);
          expect(application, Status.APPROVED);
          dao.insertDisbursement(c, id, ref, application.approvedAmount(), config.now());
          transition(
              c,
              id,
              "DISBURSE",
              Status.APPROVED,
              Status.DISBURSED,
              user,
              "Full amount; reference " + ref);
          failure.hit("disbursement");
          return disbursement(c, id);
        });
  }

  public Disbursement disbursement(Connection connection, long id) throws Exception {
    return dao.disbursement(connection, id);
  }

  public Disbursement disbursement(long id) throws Exception {
    try (Connection connection = db.open()) {
      return dao.disbursement(connection, id);
    }
  }

  public LoanApplication details(long id) throws Exception {
    try (Connection connection = db.open()) {
      return dao.application(connection, id, false);
    }
  }

  public List<Map<String, Object>> history(long id) throws Exception {
    try (var c = db.open()) {
      return dao.history(c, id);
    }
  }

  public void transition(
      Connection c, long id, String action, Status old, Status next, String user, String remarks)
      throws Exception {
    boolean allowed =
        switch (old) {
          case DRAFT -> next == Status.UNDER_REVIEW;
          case UNDER_REVIEW -> next == Status.CREDIT_APPROVAL || next == Status.REJECTED;
          case CREDIT_APPROVAL -> next == Status.APPROVED || next == Status.REJECTED;
          case APPROVED -> next == Status.DISBURSED;
          case DISBURSED -> next == Status.CORE_BANKING_PUSH && user.equals("SYSTEM");
          case CORE_BANKING_PUSH -> next == Status.EXIT && user.equals("SYSTEM");
          default -> false;
        };
    if (!allowed) throw new IllegalStateException("Invalid transition: " + old + " -> " + next);
    int changed = dao.move(c, id, old, next);
    if (changed != 1) throw new IllegalStateException("Concurrent or invalid transition");
    dao.history(c, id, action, old.name(), next.name(), user, config.now(), remarks);
  }
}
