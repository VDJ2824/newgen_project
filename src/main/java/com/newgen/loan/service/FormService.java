package com.newgen.loan.service;

import com.newgen.loan.model.Assessment;
import com.newgen.loan.model.Customer;
import com.newgen.loan.model.LoanApplication;
import com.newgen.loan.model.LoanInput;
import com.newgen.loan.utility.Config;
import com.newgen.loan.utility.Money;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class FormService {
  private final LoanService loans;
  private final Config config;

  public FormService(LoanService loans, Config config) {
    this.loans = loans;
    this.config = config;
  }

  public Path generate(long id) throws Exception {
    LoanApplication application = loans.details(id);
    if (application.approvedAmount() == null)
      throw new IllegalStateException("Credit approval is required");
    Customer customer = application.customer();
    LoanInput input = application.input();
    Assessment assessment = application.assessment();
    StringBuilder text = new StringBuilder("NEWGEN MINI LOAN — APPLICATION FORM\n");
    line(text, "application_number", application.applicationNumber());
    line(text, "product", input.product());
    line(text, "branch_code", input.branchCode());
    line(text, "branch_name", input.branchName());
    line(text, "name", customer.name());
    line(text, "date_of_birth", customer.dateOfBirth());
    line(text, "mobile", customer.mobile());
    line(text, "address", customer.address());
    line(text, "kyc_type", customer.kycType());
    line(text, "kyc_number", customer.kycNumber());
    line(text, "approved_amount", Money.format(application.approvedAmount()));
    line(text, "monthly_income", Money.format(input.income()));
    line(text, "existing_monthly_obligations", Money.format(input.obligations()));
    line(text, "proposed_emi", Money.format(assessment.emi()));
    line(text, "approved_tenure", application.approvedTenure());
    line(text, "annual_interest_rate", assessment.rate());
    line(text, "foir_percentage", assessment.foir());
    line(text, "reviewer_code", application.reviewerCode());
    line(text, "credit_code", application.creditCode());
    line(text, "decided_at", application.decidedAt());

    Files.createDirectories(config.output());
    Path target =
        config.output().resolve("application_form_" + application.applicationNumber() + ".txt");
    Path temp = Files.createTempFile(config.output(), "form-", ".tmp");
    try {
      Files.writeString(temp, text, StandardCharsets.UTF_8);
      Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
    return target;
  }

  private void line(StringBuilder text, String label, Object value) {
    text.append(label).append(": ").append(value).append('\n');
  }
}
