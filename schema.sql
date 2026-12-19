-- MySQL 8.0.16+ / InnoDB; run in an empty, dedicated database.
CREATE TABLE customer (
 customer_id BIGINT PRIMARY KEY AUTO_INCREMENT,
 name VARCHAR(120) NOT NULL, date_of_birth DATE NOT NULL,
 mobile VARCHAR(10) NOT NULL UNIQUE, address VARCHAR(500) NOT NULL,
 kyc_type VARCHAR(40) NOT NULL, kyc_number VARCHAR(80) NOT NULL,
 CHECK (mobile REGEXP '^[0-9]{10}$'), CHECK (TRIM(name) <> ''),
 CHECK (TRIM(address) <> ''), CHECK (TRIM(kyc_type) <> ''), CHECK (TRIM(kyc_number) <> '')
) ENGINE=InnoDB;
CREATE TABLE loan_application (
 application_id BIGINT PRIMARY KEY AUTO_INCREMENT,
 application_number VARCHAR(45) NOT NULL UNIQUE,
 customer_id BIGINT NOT NULL, product VARCHAR(20) NOT NULL,
 branch_code VARCHAR(30) NOT NULL, branch_name VARCHAR(100) NOT NULL,
 requested_amount DECIMAL(15,2) NOT NULL, tenure_months INT NOT NULL,
 monthly_income DECIMAL(15,2) NOT NULL, existing_monthly_obligations DECIMAL(15,2) NOT NULL,
 annual_interest_rate DECIMAL(9,6), proposed_emi DECIMAL(18,2), foir_percentage DECIMAL(40,20),
 eligible BOOLEAN, eligibility_reasons TEXT, assessment_age INT,
 status VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
 active_product VARCHAR(20) GENERATED ALWAYS AS
 (CASE WHEN status IN ('DRAFT','UNDER_REVIEW','CREDIT_APPROVAL','APPROVED') THEN product ELSE NULL END) STORED,
 created_at DATETIME(6) NOT NULL, submitted_at DATETIME(6), decided_at DATETIME(6),
 reviewer_code VARCHAR(60), credit_code VARCHAR(60), decision_reason TEXT,
 approved_amount DECIMAL(15,2), approved_tenure INT,
 FOREIGN KEY (customer_id) REFERENCES customer(customer_id),
 UNIQUE KEY one_active_product(customer_id, active_product),
 INDEX review_queue(status, submitted_at),
 CHECK (product IN ('PERSONAL','EDUCATION')),
 CHECK (status IN ('DRAFT','UNDER_REVIEW','CREDIT_APPROVAL','APPROVED','REJECTED','DISBURSED','CORE_BANKING_PUSH','EXIT')),
 CHECK (TRIM(branch_code) <> ''), CHECK (TRIM(branch_name) <> ''),
 CHECK (approved_amount IS NULL OR approved_amount = requested_amount),
 CHECK (approved_tenure IS NULL OR approved_tenure = tenure_months)
) ENGINE=InnoDB;
-- Draft financial values may be invalid: submission stores ALL failed rules, then rejects.
CREATE TABLE disbursement (
 disbursement_id BIGINT PRIMARY KEY AUTO_INCREMENT,
 application_id BIGINT NOT NULL UNIQUE, reference VARCHAR(80) NOT NULL UNIQUE,
 amount DECIMAL(15,2) NOT NULL, disbursed_at DATETIME(6) NOT NULL,
 FOREIGN KEY(application_id) REFERENCES loan_application(application_id),
 CHECK(amount > 0), CHECK(TRIM(reference) <> '')
) ENGINE=InnoDB;
CREATE TABLE application_history (
 history_id BIGINT PRIMARY KEY AUTO_INCREMENT, application_id BIGINT NOT NULL,
 action VARCHAR(40) NOT NULL, old_status VARCHAR(24), new_status VARCHAR(24) NOT NULL,
 performed_by VARCHAR(60) NOT NULL, performed_at DATETIME(6) NOT NULL, remarks TEXT NOT NULL,
 FOREIGN KEY(application_id) REFERENCES loan_application(application_id)
) ENGINE=InnoDB;
CREATE TABLE system_alert (
 alert_id BIGINT PRIMARY KEY AUTO_INCREMENT, application_id BIGINT NOT NULL,
 alert_type VARCHAR(40) NOT NULL, created_at DATETIME(6) NOT NULL,
 UNIQUE(application_id,alert_type), FOREIGN KEY(application_id) REFERENCES loan_application(application_id)
) ENGINE=InnoDB;
CREATE TABLE utility_run (
 run_id BIGINT PRIMARY KEY AUTO_INCREMENT, utility_name VARCHAR(30) NOT NULL,
 started_at DATETIME(6) NOT NULL, completed_at DATETIME(6), result VARCHAR(20) NOT NULL,
 applications_processed INT NOT NULL DEFAULT 0, alerts_created INT NOT NULL DEFAULT 0, error_message TEXT
) ENGINE=InnoDB;
CREATE TABLE NG_CORE_BANKING (
 core_id BIGINT PRIMARY KEY AUTO_INCREMENT, customer_id BIGINT NOT NULL,
 application_id BIGINT NOT NULL UNIQUE, customer_name VARCHAR(120) NOT NULL,
 address VARCHAR(500) NOT NULL, date_of_birth DATE NOT NULL,
 kyc_type VARCHAR(40) NOT NULL, kyc_number VARCHAR(80) NOT NULL,
 approved_amount DECIMAL(15,2) NOT NULL, disbursed_amount DECIMAL(15,2) NOT NULL,
 disbursed_date DATETIME(6) NOT NULL,
 FOREIGN KEY(customer_id) REFERENCES customer(customer_id),
 FOREIGN KEY(application_id) REFERENCES loan_application(application_id),
 CHECK(approved_amount = disbursed_amount)
) ENGINE=InnoDB;
