# Test case document

Use fictional customers only. Business date in automated checks: 2026-10-26. Each MySQL suite run requires a new empty `loan_test...` schema. Automated tests assert resulting persisted rows/status/history, rather than only checking printed messages.

| ID | Scenario / inputs | Expected result | Automated evidence |
|---|---|---|---|
| T01 | PERSONAL amounts 50000 / 500000, tenure 12 / 60, high income | All inclusive boundary combinations accepted | EligibilityTest.productBoundaries |
| T02 | EDUCATION amounts 100000 / 1000000, tenure 12 / 84, high income | All inclusive boundary combinations accepted; no co-borrower field | EligibilityTest.productBoundaries |
| T03 | One cent outside either amount range; one month outside either tenure range | Corresponding rule fails for both products | EligibilityTest.productBoundaries |
| T04 | Minimum incomes PERSONAL 20000, EDUCATION 15000 with minimum amount/max tenure; one cent below | At minimum passes, below reports minimum income failure | EligibilityTest.productBoundaries |
| T05 | DOB exactly 20, 21, 60, 61 years before business date; day before birthday | 20/61 fail; 21/60 pass; completed-year boundary correct | EligibilityTest.completedYearsAndFuture |
| T06 | Future DOB, short mobile, repeated mobile | Capture rejects; unique mobile database constraint also enforced | MySqlIntegrationTest.duplicateCustomerActiveAndConcurrentDraft |
| T07 | Concurrent draft requests for same customer/product | Exactly one succeeds at database uniqueness boundary | MySqlIntegrationTest.duplicateCustomerActiveAndConcurrentDraft |
| T08 | New same-product application during CREDIT_APPROVAL | Rejected as active; after REJECTED allowed | MySqlIntegrationTest.rejectionAndInvalidTransitions |
| T09 | New same-product application after DISBURSED, before push | Allowed while core remains pending | MySqlIntegrationTest.disbursementIntegrityAndConcurrentAttempt |
| T10 | PERSONAL 100000 / 12 / 12%; income 30000; obligations 5000 then 7000 | EMI 8884.88, first passes (46.28%), second fails | EligibilityTest.workedExample |
| T11 | Same loan; obligations 6115.12 / 6115.13 | Exact 50% passes, just over fails even if displayed as 50.00% | EligibilityTest.exactAndJustAboveFoir |
| T12 | Zero/negative principal/tenure/income, negative obligations | All applicable failures shown; undefined results NULL | EligibilityTest.undefinedAndMultipleFailures; MySqlIntegrationTest.allEligibilityFailuresAndTwoAtomicTransitions |
| T13 | Submit ineligible draft | Assessment plus DRAFT -> UNDER_REVIEW -> REJECTED stored atomically | MySqlIntegrationTest.allEligibilityFailuresAndTwoAtomicTransitions |
| T14 | Disburse draft, review draft, resubmit, edit after submit, edit rejected/EXIT | All rejected without extra state changes | MySqlIntegrationTest.rejectionAndInvalidTransitions; happyPathAndRestart |
| T15 | Blank/whitespace rejection reason at either decision stage | Rejected before transaction | MySqlIntegrationTest.rejectionAndInvalidTransitions |
| T16 | Review approve, credit approve | Preserved amount/tenure; reproducible Application Form with applicant/approval data | MySqlIntegrationTest.happyPathAndRestart |
| T17 | Form output path blocked after approval | Approval stays committed; regeneration to usable path succeeds | MySqlIntegrationTest.formWriteFailureLeavesApprovalRegenerable |
| T18 | Duplicate global reference on another APPROVED application; repeat disbursement | Both rejected; unchanged second application and no partial writes | MySqlIntegrationTest.disbursementIntegrityAndConcurrentAttempt |
| T19 | Two simultaneous disbursements for one application | Exactly one success, one persisted disbursement | MySqlIntegrationTest.disbursementIntegrityAndConcurrentAttempt |
| T20 | Controlled exception after submission/decision/disbursement database writes | Assessment/status/disbursement/history all roll back to prior state | MySqlIntegrationTest.controlledFailuresRollbackAllWrites |
| T21 | Review submission at 00:01 two days ago and 23:59 three days ago | Two days not overdue, three days overdue, regardless of hours elapsed | MySqlIntegrationTest.reviewCalendarDaysCsvAndRepeat |
| T22 | Run review utility twice | Valid CSV has OverdueFlag Yes/No; one alert per overdue application; zero new alerts second run; status unchanged | MySqlIntegrationTest.reviewCalendarDaysCsvAndRepeat |
| T23 | Controlled exception after core insert and intermediate status | Full case transaction rolls back; application DISBURSED, no core/history partial writes | MySqlIntegrationTest.failedCorePushRetryAndConcurrentRepeat |
| T24 | Retry, two concurrent pushes, repeat push | Eventual EXIT with exactly one core record | MySqlIntegrationTest.failedCorePushRetryAndConcurrentRepeat |
| T25 | Recreate DB/service objects after committed disbursement | Pending database work found; EXIT and viewable disbursement retained | MySqlIntegrationTest.happyPathAndRestart |
| T26 | Separate packaged-console JVM launches using same database | Customer/application/history/disbursement still visible; no duplicate core record | scripts/ConsoleSmoke.java and docs/console-smoke.txt |
| T27 | Register filters, pipeline, every daily/monthly/quarterly branch/overall query | All prepared queries execute against MySQL | MySqlIntegrationTest.allReportsExecute |
| T28 | One rejected and one draft application for a customer, then disburse second | Customer returned once before any disbursement, excluded after any disbursement; repeat count/sum correct | MySqlIntegrationTest.reportResultsAcrossAllCustomerApplications |
| T29 | Indian grouping, negative amounts, zero interest configuration | Correct INR formatting and principal/months EMI | EligibilityTest.formattingAndZeroInterestConfiguration |
| T30 | Actual configured-time scheduler, core failure then interval retry, shutdown | Scheduled review CSV/alert, eventual core EXIT and prompt shutdown | MySqlIntegrationTest.actualSchedulerRunsReviewAndRecoversCoreFailure |
| T31 | Typed customer/application JDBC round-trip, null draft fields and saved assessment | Dates, money, status, nested models and nullable fields map correctly; older snapshots remain unchanged | MySqlIntegrationTest.typedModelsRoundTripDraftAndAssessment |
| T32 | Named review/credit actions and returned statuses | Correct actor columns, requested terms and separate audit entries; rejection reason trimmed | MySqlIntegrationTest.namedDecisionsPreserveTermsAndSeparateAuditEntries |

## Additional manual presentation checks

Enter fractional tenure `12.5`: console rejects parsing before it writes a draft. Enter malformed date/decimal/menu selection: error is printed and menu continues. Use console search by ID, partial name and exact mobile. Confirm submission/decision/disbursement prints its resulting status. Confirm option 9 shows assessed rate, eligibility reasons and operator/system audit labels; option 10 shows disbursement at EXIT. Scheduling is active only while console runs; the automated scheduler test schedules a near-future execution and checks the actual job. These UI/time checks are separate from automated service/SQL assertions.

A controlled failure is injected through a constructor callback that throws after related writes but before commit. The ordinary console has no failure setting. The verification document records the runtime versions and the checks that were actually executed.
