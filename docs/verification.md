# Verification results

Verification date: 19 December 2026 (Asia/Kolkata).

## Environment

- Eclipse Temurin Java 17.0.21.1+2
- Apache Maven 3.9.9
- MySQL Community Server 9.3.0 with InnoDB

The integration suite used the fresh isolated schema `loan_test_typed_20261219` on localhost port 33317. The regular application database and customer records were not changed.

## Refactor checks

The schema, report SQL and shared eligibility calculation were preserved byte-for-byte. SHA-256 values before and after the refactor:

```text
schema.sql            1f83267c7fea37b4bbcbdd035376e72fcd475256d379a06d1e3b0cc4f852758e
reports.sql           4ac284cc3edfef2f305702f094204b57332858080d0361e18b3c5e7e8b841e18
EligibilityService    e49bd2da88d9a6a0fb33ed9318351405e1d3947946fd440e1bc0942bb3adc80c
```

Console options 0–15 and the review/credit aliases remain unchanged. The generic `decision` API was replaced with named review/credit actions; existing test assertions were updated to typed accessors and the named methods. No new framework or production dependency was added.

## Calculation and MySQL tests

The calculation-only check passed first. The complete refactored project was then clean-built and packaged on Java 17 against the fresh schema:

```sh
export LOAN_TEST_URL='jdbc:mysql://127.0.0.1:33317/loan_test_typed_20261219?connectionTimeZone=LOCAL'
# Set LOAN_TEST_USER and LOAN_TEST_PASSWORD for the isolated test account.
mvn clean package
```

Result: **20 tests passed, 0 failures, 0 errors, 0 skipped**: six calculation tests and fourteen MySQL integration tests.

All original scenarios remain: product and age boundaries, precise EMI/FOIR, invalid transitions, required reasons, duplicate/concurrent requests, complete transaction rollback, form generation/recovery, all report queries, review ageing/CSV and core retry. The two additional tests check typed customer/application JDBC mapping with nullable draft fields and saved assessment data, and named decisions with returned statuses, preserved terms and separate audit entries. Saved ineligible reasons and undefined EMI/FOIR are also checked after mapping back from MySQL.

The scheduler test executes the actual jobs at a near-future configured time, injects a core-push failure and verifies the next interval recovers. The `Controlled scheduled failure` message in the log is expected.

Evidence: [build-verification.txt](build-verification.txt). Test matrix: [test-cases.md](test-cases.md). Coverage against both PDFs: [requirements-checklist.md](requirements-checklist.md). Without LOAN_TEST_URL, Maven runs only the calculation tests.

## Packaged console smoke

After rebuilding the executable JAR:

```sh
export LOAN_SMOKE_URL="$LOAN_TEST_URL"
export LOAN_SMOKE_USER="$LOAN_TEST_USER"
export LOAN_SMOKE_PASSWORD="$LOAN_TEST_PASSWORD"
java --source 17 scripts/ConsoleSmoke.java
```

Result: **passed across eight Java 17 JVM launches**. It covers customer searches, draft editing, both products, eligibility, review and credit approval/rejection, form generation/regeneration, one-time disbursement, push to EXIT, all six report families, CSV and repeat alert safety. It now also asserts the explicit resulting-status messages for UNDER_REVIEW, CREDIT_APPROVAL, APPROVED, DISBURSED and REJECTED. It checks persisted state after process restarts.

Evidence: [console-smoke.txt](console-smoke.txt). The fictional generated form/CSV are refreshed in [examples](examples/). The review demonstration processed six pending cases: four new alerts on the first invocation and zero on the second. The [database snapshot](database-verification.txt) records seven disbursements and seven core records, with zero missing records or inconsistent amounts.

## Submission and presentation

The executable JAR is rebuilt before `scripts/PackageSubmission.java` creates the archive. Archive content checks exclude credentials, local tools, runtime output, build prompts, editor metadata, Python scripts and preview files. The final archive is also extracted for a standalone source build and a packaged startup/menu check; its result is saved in `archive-verification.txt`. The full MySQL suite and eight-process smoke described above run from the project directory, not from that extraction.

The design document and PERSONAL walkthrough in `demo-script.md` name the actual classes/methods for submission, credit approval, disbursement and core push. The PowerPoint now has four introduction slides, sixteen labeled screenshot slides and a closing slide. Screenshot spaces are intentionally empty for the presenter's own terminal captures; no screenshots are fabricated. Speaker notes retain the workflow and code pointers. The saved 21-slide PPTX is reopened/rendered with Apache POI; geometry/text checks and slide PNG inspection pass.

## Limits

MySQL 8.0.16 remains the documented minimum but was not separately tested; the actual database checks used 9.3.0. Daily scheduling was tested at a near-future time rather than overnight. Not every malformed interactive input is automated. Microsoft PowerPoint/Keynote rendering parity has not been verified. NG_CORE_BANKING is the requested local simulation, not an external bank.
