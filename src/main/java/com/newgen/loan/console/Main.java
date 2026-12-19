package com.newgen.loan.console;

import com.newgen.loan.dao.Database;
import com.newgen.loan.dao.LoanDao;
import com.newgen.loan.model.*;
import com.newgen.loan.service.*;
import com.newgen.loan.utility.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Scanner;

public final class Main {
  private final Scanner scanner = new Scanner(System.in);
  private final Config config;
  private final Database db;
  private final LoanDao dao;
  private final LoanService loans;
  private final FormService forms;
  private final ReportService reports;
  private final ReviewUtility reviews;
  private final CoreDataPush core;

  public Main() throws Exception {
    config = new Config();
    db = new Database(config);
    dao = new LoanDao();
    loans = new LoanService(db, dao, config);
    forms = new FormService(loans, config);
    reports = new ReportService(db, dao);
    reviews = new ReviewUtility(db, dao, config);
    core = new CoreDataPush(db, dao, config, loans);
  }

  private String text(String prompt) {
    System.out.print(prompt + ": ");
    if (!scanner.hasNextLine()) throw new NoSuchElementException("Input closed");
    return scanner.nextLine().trim();
  }

  private long applicationId() {
    return Long.parseLong(text("Application ID"));
  }

  private BigDecimal money(String prompt) {
    return new BigDecimal(text(prompt)).setScale(2, RoundingMode.UNNECESSARY);
  }

  private LoanInput readLoanInput() {
    return new LoanInput(
        Product.valueOf(text("Product PERSONAL / EDUCATION").toUpperCase(Locale.ROOT)),
        text("Branch code"),
        text("Branch name"),
        money("Requested INR"),
        Integer.parseInt(text("Whole months")),
        money("Monthly income INR"),
        money("Existing obligations INR"));
  }

  public void run() throws Exception {
    try (Connection connection = db.open()) {
      if (!connection.isValid(3)) throw new IllegalStateException("Database unavailable");
    }
    try (UtilityScheduler scheduler = new UtilityScheduler(config, reviews, core)) {
      scheduler.start();
      String user = LoanService.required(text("Operator code"), "Operator code");
      System.out.println("Business date: " + config.date() + " | INR | fictional demo data only");
      runMenu(user);
    }
  }

  private void runMenu(String user) {
    while (true) {
      showMenu();
      try {
        switch (text("Choice")) {
          case "0" -> {
            return;
          }
          case "1" -> createCustomer();
          case "2" -> searchCustomers();
          case "3" -> createDraft(user);
          case "4" -> editDraft(user);
          case "5" -> submitApplication(user);
          case "6", "R", "r" -> reviewDecision(user);
          case "7", "C", "c" -> creditDecision(user);
          case "8" -> disburseApplication(user);
          case "9" -> showApplicationAndHistory();
          case "10" -> printDisbursement(loans.disbursement(applicationId()));
          case "11" -> showReports();
          case "12" -> System.out.println(reviews.run());
          case "13" -> System.out.println("Core records pushed: " + core.run());
          case "14" -> System.out.println(forms.generate(applicationId()));
          case "15" -> showUtilityRuns();
          default ->
              System.out.println("Choose a listed menu item. R = review; C = credit decision.");
        }
      } catch (NoSuchElementException e) {
        return;
      } catch (Exception e) {
        System.out.println("Action failed: " + e.getMessage());
      }
    }
  }

  private void showMenu() {
    System.out.println(
        "\n1 Create customer\n"
            + "2 Search customers\n"
            + "3 Create draft\n"
            + "4 Edit draft\n"
            + "5 Submit\n"
            + "6 Review decision\n"
            + "7 Credit decision\n"
            + "8 Disburse\n"
            + "9 Application + history\n"
            + "10 Disbursement details\n"
            + "11 Reports\n"
            + "12 Run Utility Now\n"
            + "13 Run CoreDataPush\n"
            + "14 Generate Application Form\n"
            + "15 Utility run log\n"
            + "0 Exit");
  }

  private void createCustomer() throws Exception {
    long id =
        loans.createCustomer(
            text("Name"),
            LocalDate.parse(text("DOB YYYY-MM-DD")),
            text("10-digit mobile"),
            text("Address"),
            text("KYC type"),
            text("KYC number (fictional in demo)"));
    System.out.println("Customer ID: " + id);
  }

  private void searchCustomers() throws Exception {
    String field = text("Search field customer_id / name / mobile");
    List<Customer> customers = loans.search(field, text("Search value"));
    if (customers.isEmpty()) System.out.println("No records.");
    for (Customer customer : customers) {
      printCustomer(customer);
      System.out.println();
    }
  }

  private void createDraft(String user) throws Exception {
    long customerId = Long.parseLong(text("Customer ID"));
    LoanInput input = readLoanInput();
    System.out.println("Application ID: " + loans.createDraft(customerId, input, user));
  }

  private void editDraft(String user) throws Exception {
    long id = applicationId();
    loans.edit(id, readLoanInput(), user);
    System.out.println("Draft saved");
  }

  private void submitApplication(String user) throws Exception {
    long id = applicationId();
    Assessment assessment = loans.submit(id, user);
    System.out.println(
        "Eligible: "
            + assessment.eligible()
            + " | EMI: "
            + Money.format(assessment.emi())
            + " | FOIR: "
            + (assessment.foir() == null
                ? "N/A"
                : assessment.foir().setScale(2, RoundingMode.HALF_UP) + "%"));
    assessment.failures().forEach(System.out::println);
    printStatus(assessment.eligible() ? Status.UNDER_REVIEW : Status.REJECTED);
  }

  private String readDecision() {
    String choice = text("A approve / R reject").toUpperCase(Locale.ROOT);
    if (!choice.equals("A") && !choice.equals("R"))
      throw new IllegalArgumentException("Enter A or R");
    return choice;
  }

  private void reviewDecision(String user) throws Exception {
    long id = applicationId();
    Status status;
    if (readDecision().equals("A")) status = loans.approveReview(id, user);
    else status = loans.rejectReview(id, text("Rejection reason"), user);
    System.out.println("Decision committed");
    printStatus(status);
  }

  private void creditDecision(String user) throws Exception {
    long id = applicationId();
    Status status;
    if (readDecision().equals("A")) status = loans.approveCredit(id, user);
    else status = loans.rejectCredit(id, text("Rejection reason"), user);
    System.out.println("Decision committed");
    printStatus(status);
    if (status == Status.APPROVED) {
      try {
        System.out.println(forms.generate(id));
      } catch (Exception e) {
        System.out.println(
            "Approval saved; form generation failed: "
                + e.getMessage()
                + ". Use option 14 to regenerate.");
      }
    }
  }

  private void disburseApplication(String user) throws Exception {
    long id = applicationId();
    Disbursement disbursement = loans.disburse(id, text("Unique disbursement reference"), user);
    printDisbursement(disbursement);
    printStatus(Status.DISBURSED);
  }

  private void printStatus(Status status) {
    System.out.println("Resulting status: " + status);
  }

  private void showApplicationAndHistory() throws Exception {
    long id = applicationId();
    LoanApplication application = loans.details(id);
    printApplication(application);
    System.out.println("History");
    printRows(loans.history(id));
  }

  private void printCustomer(Customer customer) {
    field("customer_id", customer.id());
    field("name", customer.name());
    field("date_of_birth", customer.dateOfBirth());
    field("mobile", customer.mobile());
    field("address", customer.address());
    field("kyc_type", customer.kycType());
    field("kyc_number", customer.kycNumber());
  }

  private void printApplication(LoanApplication application) {
    LoanInput input = application.input();
    field("application_id", application.id());
    field("application_number", application.applicationNumber());
    printCustomer(application.customer());
    field("product", input.product());
    field("branch_code", input.branchCode());
    field("branch_name", input.branchName());
    field("requested_amount", input.amount());
    field("tenure_months", input.months());
    field("monthly_income", input.income());
    field("existing_monthly_obligations", input.obligations());
    Assessment assessment = application.assessment();
    if (assessment != null) {
      field("annual_interest_rate", assessment.rate());
      field("proposed_emi", assessment.emi());
      field("foir_percentage", assessment.foir());
      field("eligible", assessment.eligible());
      field("eligibility_reasons", String.join("; ", assessment.failures()));
      field("assessment_age", assessment.age());
    } else {
      System.out.println("Eligibility: not assessed (draft)");
    }
    field("status", application.status());
    field("created_at", application.createdAt());
    field("submitted_at", application.submittedAt());
    field("decided_at", application.decidedAt());
    field("reviewer_code", application.reviewerCode());
    field("credit_code", application.creditCode());
    field("decision_reason", application.decisionReason());
    field("approved_amount", application.approvedAmount());
    field("approved_tenure", application.approvedTenure());
  }

  private void printDisbursement(Disbursement disbursement) {
    field("application_number", disbursement.applicationNumber());
    field("customer", disbursement.customerName());
    field("amount", disbursement.amount());
    field("reference", disbursement.reference());
    field("disbursed_at", disbursement.disbursedAt());
  }

  private void field(String key, Object value) {
    System.out.println(key + ": " + formatField(key, value));
  }

  private String formatField(String key, Object value) {
    if (value instanceof BigDecimal decimal) {
      if (key.contains("foir") || key.contains("interest_rate"))
        return decimal.setScale(2, RoundingMode.HALF_UP) + "%";
      return Money.format(decimal);
    }
    return value == null ? "N/A" : value.toString();
  }

  private void printRows(List<Map<String, Object>> rows) {
    if (rows.isEmpty()) System.out.println("No records.");
    for (Map<String, Object> row : rows) {
      row.forEach(this::field);
      System.out.println();
    }
  }

  private void showReports() throws Exception {
    String choice =
        text(
            "Report 1 Register | 2 Pipeline | 3 Disbursement | 4 Overdue | 5 No disbursement | 6"
                + " Repeat applicants");
    switch (choice) {
      case "1" -> showRegister();
      case "2" -> {
        printRows(reports.run("pipeline_status"));
        printRows(reports.run("pipeline_branch"));
      }
      case "3" -> showDisbursementReports();
      case "4" -> printRows(reports.run("overdue", config.date(), config.date()));
      case "5" -> printRows(reports.run("no_disbursement"));
      case "6" -> printRows(reports.run("repeat"));
      default -> throw new IllegalArgumentException("Choose report 1 through 6");
    }
  }

  private void showRegister() throws Exception {
    String product = text("Product (blank = all)").toUpperCase(Locale.ROOT);
    String status = text("Status (blank = all)").toUpperCase(Locale.ROOT);
    if (!product.isBlank()) Product.valueOf(product);
    if (!status.isBlank()) Status.valueOf(status);
    printRows(
        reports.run(
            "register",
            product.isBlank() ? null : product,
            product.isBlank() ? null : product,
            status.isBlank() ? null : status,
            status.isBlank() ? null : status));
  }

  private void showDisbursementReports() throws Exception {
    LocalDate start = LocalDate.parse(text("From YYYY-MM-DD"));
    LocalDate end = LocalDate.parse(text("Through YYYY-MM-DD (inclusive)"));
    for (String period : List.of("daily", "monthly", "quarterly")) {
      System.out.println(period + " overall");
      printRows(reports.disbursements(period, false, start, end));
      System.out.println(period + " by branch");
      printRows(reports.disbursements(period, true, start, end));
    }
  }

  private void showUtilityRuns() throws Exception {
    try (Connection connection = db.open()) {
      printRows(dao.recentRuns(connection));
    }
  }

  public static void main(String[] args) {
    try {
      new Main().run();
    } catch (Exception e) {
      System.err.println("Startup failed: " + e.getMessage());
      System.exit(1);
    }
  }
}
