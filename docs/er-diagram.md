# Entity relationship diagram

```mermaid
erDiagram
    CUSTOMER ||--o{ LOAN_APPLICATION : submits
    CUSTOMER ||--o{ NG_CORE_BANKING : identifies
    LOAN_APPLICATION ||--o| DISBURSEMENT : receives
    LOAN_APPLICATION ||--o{ APPLICATION_HISTORY : audits
    LOAN_APPLICATION ||--o{ SYSTEM_ALERT : flags
    LOAN_APPLICATION ||--o| NG_CORE_BANKING : pushes
    CUSTOMER {
        bigint customer_id PK
        varchar name
        date date_of_birth
        varchar mobile UK
        varchar address
        varchar kyc_type
        varchar kyc_number
    }
    LOAN_APPLICATION {
        bigint application_id PK
        varchar application_number UK
        bigint customer_id FK
        varchar product
        varchar branch_code
        varchar branch_name
        decimal requested_amount
        int tenure_months
        decimal monthly_income
        decimal existing_monthly_obligations
        decimal annual_interest_rate
        decimal proposed_emi
        decimal foir_percentage
        boolean eligible
        text eligibility_reasons
        int assessment_age
        varchar status
        varchar active_product "Generated; unique with customer_id"
        datetime created_at
        datetime submitted_at
        datetime decided_at
        varchar reviewer_code
        varchar credit_code
        text decision_reason
        decimal approved_amount
        int approved_tenure
    }
    DISBURSEMENT {
        bigint disbursement_id PK
        bigint application_id FK,UK
        varchar reference UK
        decimal amount
        datetime disbursed_at
    }
    APPLICATION_HISTORY {
        bigint history_id PK
        bigint application_id FK
        varchar action
        varchar old_status
        varchar new_status
        varchar performed_by
        datetime performed_at
        text remarks
    }
    SYSTEM_ALERT {
        bigint alert_id PK
        bigint application_id FK
        varchar alert_type "Unique with application_id"
        datetime created_at
    }
    UTILITY_RUN {
        bigint run_id PK
        varchar utility_name
        datetime started_at
        datetime completed_at
        varchar result
        int applications_processed
        int alerts_created
        text error_message
    }
    NG_CORE_BANKING {
        bigint core_id PK
        bigint customer_id FK
        bigint application_id FK,UK
        varchar customer_name
        varchar address
        date date_of_birth
        varchar kyc_type
        varchar kyc_number
        decimal approved_amount
        decimal disbursed_amount
        datetime disbursed_date
    }
```

UTILITY_RUN is independent of applications: each invocation can process many cases and its record survives a case transaction rollback. A loan has zero or one disbursement/core row, many audit entries, and at most one alert of each type. All foreign keys use restrictive deletion; the console provides no delete operations.
