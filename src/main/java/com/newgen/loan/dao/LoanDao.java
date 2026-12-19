package com.newgen.loan.dao;

import com.newgen.loan.model.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** All SQL execution and ResultSet mapping lives here; service callers own the transaction. */
public final class LoanDao {
  private PreparedStatement prepare(Connection c, String sql, Object... params)
      throws SQLException {
    PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
    try {
      for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
      return ps;
    } catch (SQLException e) {
      ps.close();
      throw e;
    }
  }

  public int update(Connection c, String sql, Object... params) throws SQLException {
    try (var ps = prepare(c, sql, params)) {
      return ps.executeUpdate();
    }
  }

  public long insert(Connection c, String sql, Object... params) throws SQLException {
    try (var ps = prepare(c, sql, params)) {
      ps.executeUpdate();
      try (var rs = ps.getGeneratedKeys()) {
        if (!rs.next()) throw new SQLException("No generated key");
        return rs.getLong(1);
      }
    }
  }

  public List<Map<String, Object>> query(Connection c, String sql, Object... params)
      throws SQLException {
    try (var ps = prepare(c, sql, params);
        var rs = ps.executeQuery()) {
      List<Map<String, Object>> rows = new ArrayList<>();
      var meta = rs.getMetaData();
      while (rs.next()) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 1; i <= meta.getColumnCount(); i++)
          row.put(meta.getColumnLabel(i), rs.getObject(i));
        rows.add(row);
      }
      return rows;
    }
  }

  public LoanApplication application(Connection c, long id, boolean lock) throws SQLException {
    String sql =
        "SELECT * FROM loan_application WHERE application_id=?" + (lock ? " FOR UPDATE" : "");
    try (PreparedStatement ps = prepare(c, sql, id);
        ResultSet rs = ps.executeQuery()) {
      if (!rs.next()) throw new IllegalArgumentException("Application not found: " + id);
      Customer applicant = customer(c, rs.getLong("customer_id"));
      LoanInput input =
          new LoanInput(
              Product.valueOf(rs.getString("product")),
              rs.getString("branch_code"),
              rs.getString("branch_name"),
              rs.getBigDecimal("requested_amount"),
              rs.getInt("tenure_months"),
              rs.getBigDecimal("monthly_income"),
              rs.getBigDecimal("existing_monthly_obligations"));
      Assessment assessment = null;
      if (rs.getObject("eligible") != null) {
        String reasons = rs.getString("eligibility_reasons");
        List<String> failures =
            reasons == null || reasons.isBlank() ? List.of() : List.of(reasons.split("; "));
        assessment =
            new Assessment(
                rs.getBigDecimal("annual_interest_rate"),
                rs.getBigDecimal("proposed_emi"),
                rs.getBigDecimal("foir_percentage"),
                rs.getInt("assessment_age"),
                failures);
      }
      return new LoanApplication(
          rs.getLong("application_id"),
          rs.getString("application_number"),
          applicant,
          input,
          Status.valueOf(rs.getString("status")),
          assessment,
          rs.getObject("created_at", LocalDateTime.class),
          rs.getObject("submitted_at", LocalDateTime.class),
          rs.getObject("decided_at", LocalDateTime.class),
          rs.getString("reviewer_code"),
          rs.getString("credit_code"),
          rs.getString("decision_reason"),
          rs.getBigDecimal("approved_amount"),
          rs.getObject("approved_tenure", Integer.class));
    }
  }

  public Customer customer(Connection c, long id) throws SQLException {
    try (PreparedStatement ps = prepare(c, "SELECT * FROM customer WHERE customer_id=?", id);
        ResultSet rs = ps.executeQuery()) {
      if (!rs.next()) throw new IllegalArgumentException("Customer not found: " + id);
      return mapCustomer(rs);
    }
  }

  private Customer mapCustomer(ResultSet rs) throws SQLException {
    return new Customer(
        rs.getLong("customer_id"),
        rs.getString("name"),
        rs.getObject("date_of_birth", LocalDate.class),
        rs.getString("mobile"),
        rs.getString("address"),
        rs.getString("kyc_type"),
        rs.getString("kyc_number"));
  }

  public void history(
      Connection c,
      long id,
      String action,
      String old,
      String next,
      String user,
      LocalDateTime time,
      String remarks)
      throws SQLException {
    update(
        c,
        "INSERT INTO"
            + " application_history(application_id,action,old_status,new_status,performed_by,performed_at,remarks)"
            + " VALUES(?,?,?,?,?,?,?)",
        id,
        action,
        old,
        next,
        user,
        time,
        remarks);
  }

  public long createCustomer(
      Connection c,
      String name,
      java.time.LocalDate dob,
      String mobile,
      String address,
      String kycType,
      String kycNumber)
      throws SQLException {
    return insert(
        c,
        "INSERT INTO customer(name,date_of_birth,mobile,address,kyc_type,kyc_number)"
            + " VALUES(?,?,?,?,?,?)",
        name,
        dob,
        mobile,
        address,
        kycType,
        kycNumber);
  }

  public List<Customer> searchCustomers(Connection c, String field, String term)
      throws SQLException {
    if (!Set.of("customer_id", "name", "mobile").contains(field))
      throw new IllegalArgumentException("Invalid search field");
    String value =
        field.equals("name")
            ? "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%"
            : term;
    String sql =
        "SELECT * FROM customer WHERE "
            + field
            + (field.equals("name") ? " LIKE ? ESCAPE '!'" : " = ?");
    List<Customer> customers = new ArrayList<>();
    try (PreparedStatement ps = prepare(c, sql, value);
        ResultSet rs = ps.executeQuery()) {
      while (rs.next()) customers.add(mapCustomer(rs));
    }
    return customers;
  }

  public long createDraft(
      Connection c, String number, long customerId, LoanInput in, LocalDateTime time)
      throws SQLException {
    return insert(
        c,
        "INSERT INTO"
            + " loan_application(application_number,customer_id,product,branch_code,branch_name,requested_amount,tenure_months,monthly_income,existing_monthly_obligations,status,created_at)"
            + " VALUES(?,?,?,?,?,?,?,?,?,'DRAFT',?)",
        number,
        customerId,
        in.product().name(),
        in.branchCode(),
        in.branchName(),
        in.amount(),
        in.months(),
        in.income(),
        in.obligations(),
        time);
  }

  public void editDraft(Connection c, long id, LoanInput in) throws SQLException {
    update(
        c,
        "UPDATE loan_application SET"
            + " product=?,branch_code=?,branch_name=?,requested_amount=?,tenure_months=?,monthly_income=?,existing_monthly_obligations=?"
            + " WHERE application_id=?",
        in.product().name(),
        in.branchCode(),
        in.branchName(),
        in.amount(),
        in.months(),
        in.income(),
        in.obligations(),
        id);
  }

  public void saveAssessment(Connection c, long id, Assessment result, LocalDateTime time)
      throws SQLException {
    update(
        c,
        "UPDATE loan_application SET"
            + " annual_interest_rate=?,proposed_emi=?,foir_percentage=?,assessment_age=?,eligible=?,eligibility_reasons=?,submitted_at=?"
            + " WHERE application_id=?",
        result.rate(),
        result.emi(),
        result.foir(),
        result.age(),
        result.eligible(),
        String.join("; ", result.failures()),
        time,
        id);
  }

  public void saveRejection(Connection c, long id, String reason, LocalDateTime time)
      throws SQLException {
    update(
        c,
        "UPDATE loan_application SET decided_at=?,decision_reason=? WHERE application_id=?",
        time,
        reason,
        id);
  }

  public void saveDecision(
      Connection c, long id, Status stage, String reason, String user, LocalDateTime time)
      throws SQLException {
    update(
        c,
        "UPDATE loan_application SET decided_at=?,decision_reason=?,"
            + (stage == Status.CREDIT_APPROVAL ? "credit_code" : "reviewer_code")
            + "=? WHERE application_id=?",
        time,
        reason,
        user,
        id);
  }

  public void saveApproval(Connection c, long id) throws SQLException {
    update(
        c,
        "UPDATE loan_application SET approved_amount=requested_amount,approved_tenure=tenure_months"
            + " WHERE application_id=?",
        id);
  }

  public void insertDisbursement(
      Connection c, long id, String reference, BigDecimal amount, LocalDateTime time)
      throws SQLException {
    insert(
        c,
        "INSERT INTO disbursement(application_id,reference,amount,disbursed_at) VALUES(?,?,?,?)",
        id,
        reference,
        amount,
        time);
  }

  public Disbursement disbursement(Connection c, long id) throws SQLException {
    String sql =
        "SELECT a.application_id,a.application_number,c.name AS"
            + " customer,d.amount,d.reference,d.disbursed_at FROM disbursement d JOIN"
            + " loan_application a ON a.application_id=d.application_id JOIN customer c ON"
            + " c.customer_id=a.customer_id WHERE a.application_id=?";
    try (PreparedStatement ps = prepare(c, sql, id);
        ResultSet rs = ps.executeQuery()) {
      if (!rs.next()) throw new IllegalArgumentException("No disbursement");
      return new Disbursement(
          rs.getLong("application_id"),
          rs.getString("application_number"),
          rs.getString("customer"),
          rs.getBigDecimal("amount"),
          rs.getString("reference"),
          rs.getObject("disbursed_at", LocalDateTime.class));
    }
  }

  public List<Map<String, Object>> history(Connection c, long id) throws SQLException {
    return query(
        c, "SELECT * FROM application_history WHERE application_id=? ORDER BY history_id", id);
  }

  public int move(Connection c, long id, Status old, Status next) throws SQLException {
    return update(
        c,
        "UPDATE loan_application SET status=? WHERE application_id=? AND status=?",
        next.name(),
        id,
        old.name());
  }

  public List<PendingReview> pendingReviews(Connection c, LocalDate date) throws SQLException {
    String sql =
        "SELECT a.application_id,a.application_number,c.name AS customer,a.requested_amount,"
            + "a.submitted_at,DATEDIFF(?,DATE(a.submitted_at)) AS days_waiting"
            + " FROM loan_application a JOIN customer c ON c.customer_id=a.customer_id"
            + " WHERE a.status='UNDER_REVIEW' ORDER BY a.application_id";
    List<PendingReview> reviews = new ArrayList<>();
    try (PreparedStatement ps = prepare(c, sql, date);
        ResultSet rs = ps.executeQuery()) {
      while (rs.next())
        reviews.add(
            new PendingReview(
                rs.getLong("application_id"),
                rs.getString("application_number"),
                rs.getString("customer"),
                rs.getBigDecimal("requested_amount"),
                rs.getObject("submitted_at", LocalDateTime.class),
                rs.getInt("days_waiting")));
    }
    return reviews;
  }

  public int createReviewAlert(Connection c, long id, LocalDateTime time) throws SQLException {
    // Fixed type, known parent and validated timestamp: the only ignored conflict is the unique
    // alert key.
    return update(
        c,
        "INSERT IGNORE INTO system_alert(application_id,alert_type,created_at)"
            + " VALUES(?,'REVIEW_OVERDUE',?)",
        id,
        time);
  }

  public long startRun(Connection c, String utility, LocalDateTime time) throws SQLException {
    return insert(
        c,
        "INSERT INTO utility_run(utility_name,started_at,result) VALUES(?,?,'RUNNING')",
        utility,
        time);
  }

  public void finishRun(
      Connection c,
      long run,
      String result,
      int processed,
      int alerts,
      String error,
      LocalDateTime time)
      throws SQLException {
    update(
        c,
        "UPDATE utility_run SET"
            + " completed_at=?,result=?,applications_processed=?,alerts_created=?,error_message=?"
            + " WHERE run_id=?",
        time,
        result,
        processed,
        alerts,
        error,
        run);
  }

  public List<Long> pendingCore(Connection c) throws SQLException {
    List<Long> ids = new ArrayList<>();
    try (PreparedStatement ps =
            prepare(
                c,
                "SELECT application_id FROM loan_application WHERE status='DISBURSED' ORDER BY"
                    + " application_id");
        ResultSet rs = ps.executeQuery()) {
      while (rs.next()) ids.add(rs.getLong("application_id"));
    }
    return ids;
  }

  public int insertCore(Connection c, long id) throws SQLException {
    return update(
        c,
        "INSERT INTO"
            + " NG_CORE_BANKING(customer_id,application_id,customer_name,address,date_of_birth,kyc_type,kyc_number,approved_amount,disbursed_amount,disbursed_date)"
            + " SELECT"
            + " c.customer_id,a.application_id,c.name,c.address,c.date_of_birth,c.kyc_type,c.kyc_number,a.approved_amount,d.amount,d.disbursed_at"
            + " FROM loan_application a JOIN customer c ON c.customer_id=a.customer_id JOIN"
            + " disbursement d ON d.application_id=a.application_id WHERE a.application_id=?",
        id);
  }

  public List<Map<String, Object>> recentRuns(Connection c) throws SQLException {
    return query(c, "SELECT * FROM utility_run ORDER BY run_id DESC LIMIT 20");
  }
}
