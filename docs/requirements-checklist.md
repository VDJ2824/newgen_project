# Requirements checklist

Sources: [Loan Origination Application](briefs/Loan_Origination_Application.pdf), sections 1–6, and [Candidate Briefing](briefs/Loan_Origination_Application_Candidate_Briefing.pdf), slides 3–13. Both were reviewed for this refactor. The status interpretation is documented in README and design.md; the console-only scope is retained.

| Requirement | Implementation / evidence |
|---|---|
| Java 17, JDBC, MySQL, console and layers | Maven release 17; Main/Scanner; DAO/service/model/utility packages |
| Customer create/search by ID, name, mobile; DOB and unique 10-digit mobile | LoanService.createCustomer/search; typed Customer mapping; duplicateCustomerActiveAndConcurrentDraft; console smoke |
| Address/KYC for core banking | Customer fields, FormService, unchanged core SQL join |
| Draft capture, branch and product, editing only in DRAFT | LoanInput; createDraft/edit; rejectionAndInvalidTransitions |
| Amount/tenure/minimum-income inclusive boundaries for both products | Config + shared EligibilityService.assess; productBoundaries |
| Completed ages 20, 21, 60, 61; future DOB | completedYearsAndFuture; capture and submission validation |
| BigDecimal EMI and rounded-EMI FOIR, exact 50% decision | workedExample; exactAndJustAboveFoir; calculation service unchanged |
| All failed rules saved; undefined calculations not invented | Assessment mapping; undefinedAndMultipleFailures; allEligibilityFailuresAndTwoAtomicTransitions |
| Configurable business date and current time; INR grouping | Config/Money; formattingAndZeroInterestConfiguration; business-date integration assertions |
| One active customer/product, including concurrent attempts | Unchanged generated column and unique key; duplicateCustomerActiveAndConcurrentDraft |
| Review and credit decisions; required reasons; preserved terms | Four named actions/private applyDecision; rejectionAndInvalidTransitions; namedDecisionsPreserveTermsAndSeparateAuditEntries |
| Application Form on credit confirmation; saved-data regeneration | Main.creditDecision -> FormService.generate; formWriteFailureLeavesApprovalRegenerable; smoke |
| One full disbursement and globally unique reference | LoanService.disburse; typed Disbursement; disbursementIntegrityAndConcurrentAttempt |
| Audit action, old/new status, actor, time and remarks | Unchanged application_history and transition; happyPathAndRestart |
| Atomic submit, decisions, disbursement; rollback after controlled failure | Database.transaction; controlledFailuresRollbackAllWrites |
| State guards and read-only terminal/manual stages | expect/transition; rejectionAndInvalidTransitions; named API tests |
| Six SQL reports and branch/period breakdowns | Unchanged reports.sql; allReportsExecute; reportResultsAcrossAllCustomerApplications; smoke |
| Seven tables, keys, foreign keys and uniqueness | Unchanged schema.sql, including NG_CORE_BANKING |
| Daily ScheduledExecutorService review job and Run Utility Now | UtilityScheduler/ReviewUtility; actualSchedulerRunsReviewAndRecoversCoreFailure |
| More than two calendar days; alert once; status unchanged | PendingReview.overdue; reviewCalendarDaysCsvAndRepeat |
| Pending-review CSV with OverdueFlag and utility run outcomes | ReviewBatch/exportCsv; reviewCalendarDaysCsvAndRepeat; smoke and run log |
| Startup/periodic core push; fields from customer, loan and disbursement | CoreDataPush; typed ID queue; unchanged insertCore SQL |
| Atomic PUSH/core/EXIT; retry, repeat and concurrent safety | pushApplication; failedCorePushRetryAndConcurrentRepeat |
| Persistence across restarts | happyPathAndRestart; eight-process packaged console smoke |
| Source, SQL, design, ER, test cases and PowerPoint | Submission archive; docs/design.md, er-diagram.md, test-cases.md, demo.pptx |
| Explainable code path through submission, credit, disbursement and push | docs/demo-script.md code walkthrough |

The new typed-model checks supplement the existing scenarios rather than replacing them. Check verification.md for which commands actually ran and remaining environment limits.
