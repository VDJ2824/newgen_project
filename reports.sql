-- JDBC positional parameters: register product twice, status twice (NULL = all); overdue business date twice.
-- Disbursements: inclusive start midnight and exclusive day-after-end midnight.

-- name: register
SELECT a.application_number,c.name AS customer,a.product,a.requested_amount,a.proposed_emi,a.status,a.submitted_at
FROM loan_application a JOIN customer c ON c.customer_id=a.customer_id
WHERE (? IS NULL OR a.product=?) AND (? IS NULL OR a.status=?) ORDER BY a.application_id;

-- name: pipeline_status
SELECT product,status,COUNT(*) AS application_count,SUM(requested_amount) AS total_requested
FROM loan_application GROUP BY product,status ORDER BY product,status;

-- name: pipeline_branch
SELECT branch_code,branch_name,product,COUNT(*) AS application_count,SUM(requested_amount) AS total_requested
FROM loan_application GROUP BY branch_code,branch_name,product ORDER BY branch_code,product;

-- name: overdue
SELECT a.application_number,c.name AS customer,a.requested_amount,DATEDIFF(?,DATE(a.submitted_at)) AS days_waiting
FROM loan_application a JOIN customer c ON c.customer_id=a.customer_id
WHERE a.status='UNDER_REVIEW' AND DATEDIFF(?,DATE(a.submitted_at))>2 ORDER BY a.submitted_at;

-- name: no_disbursement
SELECT c.customer_id,c.name,c.mobile FROM customer c
WHERE EXISTS(SELECT 1 FROM loan_application a WHERE a.customer_id=c.customer_id)
AND NOT EXISTS(SELECT 1 FROM loan_application a JOIN disbursement d ON d.application_id=a.application_id WHERE a.customer_id=c.customer_id)
ORDER BY c.customer_id;

-- name: repeat
SELECT c.customer_id,c.name,COUNT(*) AS application_count,SUM(a.requested_amount) AS total_requested
FROM customer c JOIN loan_application a ON a.customer_id=c.customer_id
GROUP BY c.customer_id,c.name HAVING COUNT(*)>1 ORDER BY c.customer_id;

-- name: disbursement_daily
SELECT DATE(d.disbursed_at) AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY period ORDER BY period;

-- name: disbursement_daily_branch
SELECT a.branch_code,a.branch_name,DATE(d.disbursed_at) AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY a.branch_code,a.branch_name,period ORDER BY a.branch_code,a.branch_name,period;

-- name: disbursement_monthly
SELECT DATE_FORMAT(d.disbursed_at,'%Y-%m') AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY period ORDER BY period;

-- name: disbursement_monthly_branch
SELECT a.branch_code,a.branch_name,DATE_FORMAT(d.disbursed_at,'%Y-%m') AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY a.branch_code,a.branch_name,period ORDER BY a.branch_code,a.branch_name,period;

-- name: disbursement_quarterly
SELECT CONCAT(YEAR(d.disbursed_at),'-Q',QUARTER(d.disbursed_at)) AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY period ORDER BY period;

-- name: disbursement_quarterly_branch
SELECT a.branch_code,a.branch_name,CONCAT(YEAR(d.disbursed_at),'-Q',QUARTER(d.disbursed_at)) AS period,COUNT(*) AS disbursement_count,SUM(d.amount) AS total_disbursed
FROM disbursement d JOIN loan_application a ON a.application_id=d.application_id
WHERE d.disbursed_at >= ? AND d.disbursed_at < ?
GROUP BY a.branch_code,a.branch_name,period ORDER BY a.branch_code,a.branch_name,period;
