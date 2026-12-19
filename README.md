# Mini Loan Origination Application

A Java 17 console application for PERSONAL and EDUCATION loans. It covers customer capture, eligibility checks, review and credit decisions, simulated disbursement, SQL reports and background processing.

## Requirements

- JDK 17
- Maven 3.9 or later
- MySQL 8.0.16 or later, using InnoDB

The project has been tested with Java 17 and MySQL 9.3. All application features and test helpers are written in Java.

## Database setup

Log in to MySQL as an administrator and create the database and application account. Replace the example password with your own local password.

```sql
CREATE DATABASE newgen_loan CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'loan_app'@'localhost' IDENTIFIED BY 'YOUR_LOCAL_PASSWORD';
GRANT SELECT, INSERT, UPDATE ON newgen_loan.* TO 'loan_app'@'localhost';
```

Import the tables once, from the project directory:

```sh
mysql -u root -p newgen_loan < schema.sql
```

If the database and user already exist, do not create them again. Use `ALTER USER` to change the password if needed. Do not reimport the schema into a database that already contains the application tables.

Copy the configuration template:

```sh
cp config.example.properties config.properties
```

Edit `config.properties` and add the application credentials:

```properties
db.user=loan_app
db.password=YOUR_LOCAL_PASSWORD
```

The default database URL is `jdbc:mysql://localhost:3306/newgen_loan?connectionTimeZone=LOCAL`. Change `db.url` if your MySQL host or port differs. The variables `LOAN_DB_URL`, `LOAN_DB_USER` and `LOAN_DB_PASSWORD`, when set, override the file values. `config.properties` is excluded from version control and the submission archive.

## Build and run

```sh
mvn clean package
java -jar target/mini-loan-1.0.0.jar
```

Enter an operator code such as `CAMPUS01`. It is recorded in audit history and is not a password.

## Example walkthrough

Use fictional customer and KYC details.

1. Choose **1** to create a customer. Example: `Fictional Demo`, DOB `1996-10-26`, mobile `9876543210`, address `123 Fictional Lane`, KYC type `TEST_ID`, number `FICTIONAL-001`.
2. Choose **3** to create a draft using the returned customer ID. Enter PERSONAL, branch `BR01` / `Demo Branch`, amount `100000`, tenure `12`, income `30000` and obligations `5000`. Save the application ID.
3. Choose **5** to submit. EMI should be INR 8,884.88 and FOIR 46.28%. Choose **9** to see the assessment and history.
4. Choose **6**, then `A`, for reviewer approval. Choose **7**, then `A`, for credit confirmation. The application form is written to `output/`. A rejection at either stage requires a reason.
5. Choose **8** to disburse, using a new reference such as `DEMO-001`. Choose **10** to view its confirmation later.
6. Choose **13** to push the record to core banking immediately, or wait for the scheduled run. Choose **9** to confirm EXIT and inspect history.
7. Choose **11** for reports, **12** to run the review utility, or **15** to inspect utility logs. Choose **14** to regenerate an approved application's form. Choose **0** to exit.

Search is option **2**. Draft editing is option **4**; editing is rejected once submitted. EDUCATION loans follow the same workflow and do not have a co-borrower.

## Rules and configuration

The status sequence is:

```text
DRAFT -> UNDER_REVIEW -> CREDIT_APPROVAL -> APPROVED -> DISBURSED -> CORE_BANKING_PUSH -> EXIT
```

Ineligible submissions record UNDER_REVIEW followed by REJECTED in one transaction. A reviewer or credit approver can also reject with a reason. DISBURSEMENT in the assignment refers to the action that moves APPROVED to DISBURSED. Only the system performs the later core-push and EXIT transitions.

Active means DRAFT, UNDER_REVIEW, CREDIT_APPROVAL or APPROVED. A generated-column unique key prevents two active applications for the same customer/product, including concurrent attempts. A new application is allowed after rejection or disbursement.

Age is checked at submission using completed years, inclusive 21–60. Mobile numbers must be unique and contain exactly ten digits. Product limits and rates are configured in `config.properties`; restart after changing them. Submission stores the applied rate and assessment, so later rule changes do not alter submitted cases.

EMI uses BigDecimal and is rounded to cents before FOIR. The 50% limit is checked before rounding FOIR for display. For the example loan above, obligations of 6115.12 give exactly 50%; 6115.13 fail even though the displayed value rounds to 50.00%. All applicable failures are saved together, with NULL for undefined calculations.

Useful configuration keys:

| Key | Default | Purpose |
|---|---|---|
| `business.date` | Today | Date used for eligibility, ageing and business timestamps |
| `business.zone` | Asia/Kolkata | Local time zone |
| `review.time` | 18:00 | Daily review utility time |
| `core.interval.seconds` | 60 | Core push retry interval |
| `output.dir` | output | Application forms and CSV exports |

Both scheduled jobs run while the console is open. Core push also runs at startup. Pending database work survives restarts. A failed form write does not undo approval; option 14 regenerates it. The review utility exports `pending_reviews_YYYYMMDD.csv`, flags reviews older than two calendar days and avoids duplicate alerts.

## Code overview

`LoanDao` maps workflow rows to immutable `Customer` and `LoanApplication` records. An application contains its customer, `LoanInput`, saved `Assessment` and typed status/approval fields. `Disbursement` and `PendingReview` carry confirmation/queue data. Reports and history keep generic table rows.

`LoanService` exposes `approveReview`, `rejectReview`, `approveCredit` and `rejectCredit`; the common transaction is private. Console options remain numbered 0–15, with named handler methods and a resulting-status line after submission, decisions and disbursement. See `docs/demo-script.md` for the exact methods to open during a PERSONAL walkthrough.

## Tests and demonstration

```sh
mvn test
```

Without a test database, this runs the six calculation tests. To run the MySQL tests, create a new empty schema named `loan_test_demo`. The test account needs table-creation privileges on that schema. Do not use your application database.

```sh
unset LOAN_DB_URL LOAN_DB_USER LOAN_DB_PASSWORD
export LOAN_TEST_URL='jdbc:mysql://localhost:3306/loan_test_demo?connectionTimeZone=LOCAL'
export LOAN_TEST_USER=your_test_user
# Set LOAN_TEST_PASSWORD securely in your environment.
mvn clean package
```

Use a different empty test schema for each full test run. Tests initialize tables and leave fictional records for inspection; they do not drop existing tables.

The packaged-console demonstration can then use that initialized schema:

```sh
export LOAN_SMOKE_URL="$LOAN_TEST_URL"
export LOAN_SMOKE_USER="$LOAN_TEST_USER"
export LOAN_SMOKE_PASSWORD="$LOAN_TEST_PASSWORD"
java --source 17 scripts/ConsoleSmoke.java
```

It exercises both products and all six report families across eight JVM launches. See `docs/test-cases.md`, `docs/verification.md` and the saved logs for coverage and results.

## Project layout

- `src/main/java/com/newgen/loan/`: model, console, service, DAO and utility packages
- `src/test/java/`: JUnit tests
- `docs/requirements-checklist.md`: coverage against both assignment PDFs
- `schema.sql` and `reports.sql`: schema and parameterized report queries
- `docs/design.md`, `docs/er-diagram.md`, `docs/test-cases.md`: design and testing documents
- `docs/demo.pptx`: introduction, editable terminal-screenshot spaces and closing slide
- `docs/screenshots-guide.md`: which tested options belong on each screenshot slide
- `docs/demo-script.md`: live walkthrough and common questions
- `docs/examples/`: fictional generated form and CSV samples

Operator codes are audit labels, not authenticated accounts. NG_CORE_BANKING is a local simulation. Background processing requires a running application; an interrupted utility may leave a RUNNING log entry, while uncommitted business changes roll back.

## Create the submission

After building, run:

```sh
java --source 17 scripts/PackageSubmission.java
```

This creates `submission.zip` with the source, tests, SQL, documentation and executable JAR. It leaves out credentials, runtime output, local tools, build prompts and preview files.
