# Design document

## Scope and status mapping

The application follows the customer, eligibility, decision, reporting and utility requirements in both assignment PDFs. It remains a Java 17 console application using Scanner, Maven, JDBC and MySQL.

The PDFs mix stage labels with simplified status names. The existing mapping is preserved:

```text
DRAFT -> UNDER_REVIEW -> CREDIT_APPROVAL -> APPROVED -> DISBURSED -> CORE_BANKING_PUSH -> EXIT
```

An ineligible submission records DRAFT -> UNDER_REVIEW -> REJECTED in one transaction. Review or credit can also reject with a reason. CREDIT_APPROVAL is an active status. DISBURSEMENT is the action leaving APPROVED for DISBURSED. After DISBURSED, changes are system-controlled; REJECTED and EXIT are terminal. No schema migration is needed for this refactor.

## Classes and responsibilities

| Area | Classes | Responsibility |
|---|---|---|
| Console | `Main` | Reads inputs, calls one workflow action and prints results |
| Workflow models | `Customer`, `LoanApplication`, `LoanInput`, `Assessment`, `Disbursement` | Carries typed data between DAO, services and console |
| Business rules | `LoanService`, `EligibilityService` | Validates actions and calculates eligibility |
| Database | `Database`, `LoanDao` | Owns JDBC connections, transactions, SQL and row mapping |
| Files and reports | `FormService`, `ReportService` | Generates saved approval forms and runs report SQL |
| Background jobs | `ReviewUtility`, `CoreDataPush`, `UtilityScheduler` | Reviews pending work, exports CSV and pushes banking records |

`LoanApplication` is an immutable snapshot composed of a `Customer`, the existing `LoanInput` and a nullable saved `Assessment`. Drafts have no assessment or approved amount/tenure yet. BigDecimal, LocalDate, LocalDateTime and Status are used at workflow handoffs. The DAO maps ResultSet values directly into these records, including nullable draft fields. Services and the form generator no longer cast generic maps to recover customer or loan fields.

`Disbursement` carries the confirmation fields. `PendingReview` is a small typed queue projection; its days-waiting value is calculated by MySQL. Reports, history and utility logs retain generic rows because they are displayed as tables with different columns. Generic parameter binding remains inside the DAO.

## Console and decisions

The menu still uses options 0–15 and Scanner. Longer options are methods such as `submitApplication`, `reviewDecision`, `creditDecision`, `disburseApplication`, `showApplicationAndHistory` and `showReports`. Submission, decisions and disbursement print the status committed by that action. An application view shows its current database status, which may already have advanced to EXIT through the background job.

The service exposes `approveReview`, `rejectReview`, `approveCredit` and `rejectCredit`. They share the private `applyDecision` transaction. That method checks the expected stage, requires a nonblank rejection reason, saves the appropriate actor/decision metadata and records the transition. Review and credit keep separate audit entries. Credit approval copies the requested amount and tenure without negotiating different terms.

## Transaction boundaries

`Database.transaction(Work<T>)` opens a connection, disables auto-commit, invokes the supplied work and commits. An exception rolls back the whole operation. Workflow operations lock the application with SELECT FOR UPDATE and use guarded status updates.

| Operation | Changes committed together |
|---|---|
| Create or edit draft | Inputs and CREATE/EDIT history |
| Submit | Rate, EMI, FOIR, age, reasons, submission time, SUBMIT and optional AUTO_REJECT |
| Review or credit decision | Actor/reason/date, approval fields when relevant, status and history |
| Disburse | One full-amount disbursement, DISBURSED status and history |
| Push one core case | CORE_BANKING_PUSH status/history, destination record, EXIT status/history |

Unique mobile, active-customer/product, disbursement reference/application, alert application/type and core application keys are unchanged. These constraints protect concurrent requests independently of Java validation. `schema.sql` and `reports.sql` are unchanged.

Filesystem writes are outside MySQL transactions. `Main.creditDecision` commits approval through `LoanService.approveCredit`, then calls `FormService.generate`. A failed write is reported and option 14 can regenerate the form from saved data. CSV export follows committed review alerts; an export failure marks the utility run FAILED and a retry can export again without duplicating alerts.

## Eligibility and time

There is one `EligibilityService.assess` calculation for both products. Product ranges, minimum income and interest are still configuration values. BigDecimal EMI is rounded HALF_UP to cents before FOIR. The inclusive 50% decision uses exact cross-multiplication before display rounding. Invalid inputs collect all applicable reasons; undefined calculations stay NULL. Submission saves the applied values, so later rule changes do not recalculate an existing case.

Age uses completed years on the business date. Business timestamps combine the configured date with current local time. DATEDIFF on the submission date gives calendar-day review ageing. Scheduling uses the actual wall clock, independently of a frozen business date. The existing calculation implementation is unchanged by this refactor.

## Background jobs

The same `ReviewUtility.run` handles scheduled and manual execution. `collectPendingReviews` returns a named `ReviewBatch` containing a copied list of typed `PendingReview` rows and the number of alerts created. `exportCsv` writes the snapshot with quoted fields and OverdueFlag. No Object array or unchecked cast is needed. Review status remains unchanged.

`LoanDao.pendingCore` returns `List<Long>`. `CoreDataPush.run` discovers that queue from the database; its private `pushApplication` uses one transaction per ID. It locks and rechecks DISBURSED before inserting the destination and advancing to EXIT. A concurrent worker skips an already completed case. A failed insert/history write rolls back to DISBURSED for the next run. One bad case does not stop later queued IDs.

`UtilityScheduler` retains ScheduledExecutorService: review runs daily at a configured time, and core push runs at startup and a configured interval. Errors are caught so later scheduled executions can retry. Jobs require a running application. A killed process can leave an unfinished RUNNING utility log; uncommitted business writes roll back and pending cases remain discoverable.

## Object-oriented choices

- **Encapsulation:** records expose read-only workflow snapshots; Assessment and ReviewBatch copy their lists. Private console helpers and service checks keep implementation details inside their class.
- **Abstraction:** callers request a workflow action or DAO operation without handling ResultSet columns or commit/rollback details.
- **Composition:** Main holds services; LoanService uses Database, LoanDao and EligibilityService; LoanApplication groups Customer, LoanInput and Assessment.
- **Polymorphism:** the existing `Work<T>` transaction callback executes different operation lambdas through the same transaction wrapper. The existing failure callback supplies a no-op in normal use and a throwing implementation in rollback tests.

No new interface hierarchy, framework, base repository or product strategy was added. The existing callbacks solve the transaction/testing problem without adding classes solely to demonstrate terminology.

## Verification

Existing calculation and MySQL assertions are retained with typed accessors and named decision calls. Added checks cover customer/application round-tripping, nullable draft fields, saved assessment/reasons, returned decision statuses and separate audit entries. The console smoke test also checks the resulting-status messages. See `requirements-checklist.md`, `test-cases.md` and `verification.md` for requirement coverage and actual results.
