-- Exact values in the PAY URL prepared for the customer. Historical values are unknown;
-- do not fabricate them from CreatedAt or from today's merchant configuration.
ALTER TABLE dbo.PaymentAttempt ADD PayTxnRef varchar(100) NULL,
    PayCreateDate char(14) NULL, PayTmnCode varchar(8) NULL;
GO
ALTER TABLE dbo.PaymentAttempt ADD CONSTRAINT CK_Payment_PaySnapshot CHECK (
    (PayTxnRef IS NULL AND PayCreateDate IS NULL AND PayTmnCode IS NULL) OR
    (PayTxnRef IS NOT NULL AND PayCreateDate IS NOT NULL AND PayTmnCode IS NOT NULL
     AND LEN(PayTxnRef) BETWEEN 1 AND 100 AND LEN(PayCreateDate)=14
     AND PayCreateDate NOT LIKE '%[^0-9]%' AND LEN(PayTmnCode)=8));
