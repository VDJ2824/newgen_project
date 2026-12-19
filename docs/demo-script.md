# Demonstration script

Suggested length: 10–15 minutes; shorten the screenshot section as needed. Open `demo.pptx` in slide-show mode; the speaker notes contain the steps and explanations for each slide. Keep Terminal and a text editor available for the live section.

The slides use recorded fictional test data. The customer/application IDs and unique reference shown there belong to that recorded run. During a fresh live demo, use the IDs your console returns and a new mobile/reference.

The deck starts with four introduction slides. Slides 5–20 contain labeled spaces for your own terminal captures; slide 21 closes the presentation. Add screenshots before presenting. See `screenshots-guide.md` for the slide-to-option mapping.

## Before presenting

1. Confirm Java 17, Maven and MySQL are available. Follow README database setup if this is a new machine.
2. Set the application credentials in the ignored `config.properties` file or environment. Do not display the password file on screen.
3. Build and start the application:

   ```sh
   mvn clean package
   java -jar target/mini-loan-1.0.0.jar
   ```

4. Enter operator code `CAMPUS01`. Have a fictional customer, an unused ten-digit mobile and a new disbursement reference ready.
5. Keep `docs/examples/application-form.txt` and `docs/examples/pending-reviews.csv` available as recorded output examples.

## Live walkthrough

### 1. Customer and draft — slides 5–6

Choose **1** and create a customer with fictional name/address, DOB `1996-10-26`, a unique mobile and KYC `TEST_ID` / `FICTIONAL-001`. Save the customer ID.

Choose **2** to show a customer search. Choose **3** and enter:

| Input | Value |
|---|---|
| Customer | Returned customer ID |
| Product | PERSONAL |
| Branch | BR01 / Demo Branch |
| Requested amount | 100000 |
| Tenure | 12 |
| Monthly income | 30000 |
| Existing obligations | 5000 |

Save the application ID. Option **4** can demonstrate a draft edit before submission.

Say: “The draft saves the captured inputs. Business eligibility is assessed on submission.”

### 2. Eligibility — slide 7

Choose **5** and enter the application ID. Confirm EMI **INR 8,884.88**, FOIR **46.28%**, and eligibility true.

Choose **9** to show the saved assessment/history. Explain that income 30000 and obligations 7000 would fail. The exact 50% and just-above cases in the slide are also covered by calculation tests; there is no need to manually alter a submitted application.

### 3. Decisions and Application Form — slides 8–9

Choose **6**, application ID, `A`. Choose **7**, same ID, `A`.

Open the generated `output/application_form_<application-number>.txt` in a text editor. Point out applicant, approved amount/tenure, EMI and operator codes. Option **14** regenerates the form.

Say: “Credit confirmation commits the approval before writing the file. If the file write fails, the saved approval can regenerate it.”

### 4. Disbursement and EXIT — slides 10–11 and 19

Choose **8**, enter the ID and a new unique reference. Show the amount/reference confirmation.

Choose **13** to run core push immediately, then **9** to show EXIT and audit transitions. Choose **10** to show the disbursement is still available. The scheduled core job may already have moved the case; this is expected.

Say: “The disbursement insert, status and history are one transaction. The later core push uses a separate transaction and can retry after failure.”

### 5. Reports — slides 12–17

Choose **11**. Show the register filtered by PERSONAL / EXIT, then pipeline and disbursement reports. Use a date range containing your demo's business date. Briefly identify the overdue, no-disbursement and repeat-applicant reports.

### 6. Review utility and CSV — slide 18

Choose **12** and open the returned CSV path. Choose **12** again, then **15** to inspect saved utility runs.

A newly submitted review is not overdue. To demonstrate the three-day case, use the recorded CSV or the isolated Java demonstration described below. Do not change the business date of your regular application database merely to force an overdue result.

The verified isolated run processed six pending reviews. The first invocation created four new alerts and the second created zero. The existing alerts account for the remaining pending reviews.

### 7. Explain the implementation — slides 3–4 and 19

Show `LoanService.disburse`, `Database.transaction`, and the unique keys in `schema.sql` if asked. Mention that the submitted project was clean-built and tested on Java 17: 20 passing tests and eight console JVM launches.

## Automated demonstration

Use the README test setup to create a fresh empty `loan_test...` schema and run the full MySQL tests. Then reuse that initialized test schema:

```sh
export LOAN_SMOKE_URL="$LOAN_TEST_URL"
export LOAN_SMOKE_USER="$LOAN_TEST_USER"
export LOAN_SMOKE_PASSWORD="$LOAN_TEST_PASSWORD"
java --source 17 scripts/ConsoleSmoke.java
```

The helper runs the console in eight Java processes, advances the isolated demo's business date for overdue checks, verifies output and saves `docs/console-smoke.txt`. It does not calculate loans or write banking records itself.

## Likely questions

- **Why round EMI before FOIR?** The rule defines FOIR using EMI rounded to two decimals. The 50% comparison itself is exact and precedes display rounding.
- **How are active duplicates prevented?** A generated column contains the product for active statuses and NULL otherwise. A unique customer/product key blocks concurrent active inserts.
- **Why both row locking and unique constraints?** The row lock serializes decisions on one application; constraints independently protect references, disbursements, alerts and core records.
- **What happens if core push fails?** Its status changes, core insert and audit entries roll back together. The case stays DISBURSED and is rediscovered next run.
- **Is core banking a real external service?** No. NG_CORE_BANKING is the assignment's local destination simulation.
- **Are operator codes authentication?** No. They identify the actor in audit history for this console assignment.

## Code walkthrough: one PERSONAL application

Use the example amount 100000, tenure 12, income 30000 and obligations 5000. Open these methods in order. All Java paths below start at `src/main/java/com/newgen/loan/`.

1. **Submission:** open `console/Main.java` → `submitApplication`, then `service/LoanService.java` → `submit`. `dao/LoanDao.java` → `application` locks the draft and returns a typed LoanApplication with its Customer and LoanInput. `service/EligibilityService.java` → `assess` checks completed age, product limits and affordability. EMI is 8884.88 and FOIR is about 46.28%. `saveAssessment` writes the applied rate, results, age, reasons and submission date; `transition` writes UNDER_REVIEW and audit history. Ineligible cases also record REJECTED before committing. Any database failure rolls the whole submission back, leaving the original draft.

2. **Credit approval:** after reviewer approval, open `Main.creditDecision`, then `LoanService.approveCredit` and private `applyDecision`. The expected status must be CREDIT_APPROVAL. `LoanDao.saveDecision` saves the credit actor/date and `saveApproval` copies the requested amount and tenure. `transition` records APPROVED and its separate CREDIT_DECISION history. `dao/Database.java` → `transaction` commits these writes together or rolls them all back. After commit, Main calls `service/FormService.java` → `generate`; a file-write failure leaves approval saved and option 14 can retry.

3. **Disbursement:** open `Main.disburseApplication`, then `LoanService.disburse`. The locked application must be APPROVED. `LoanDao.insertDisbursement` writes the full typed approved amount and reference; `transition` records DISBURSED and history. A repeated application/reference or any later write failure rolls everything back, so there is no partial payment record. The console prints the committed action status; the background job can subsequently advance the case.

4. **Core push:** open `utility/CoreDataPush.java` → `run`, then private `pushApplication`. `LoanDao.pendingCore` supplies typed IDs from saved DISBURSED rows. The callback locks and rechecks one application, records CORE_BANKING_PUSH, calls `LoanDao.insertCore` to copy customer/loan/disbursement data, and records EXIT. All writes share one `Database.transaction`. Failure returns the case to DISBURSED with no partial core row or push history; the next run retries. A competing worker sees an already completed status and skips it.
