ALTER TABLE dbo.PaymentAttempt ADD RequestIp varchar(45) NULL, CheckoutGeneration int NULL, CheckoutFoodRevision bigint NULL,
    CheckCount int NOT NULL CONSTRAINT DF_PaymentAttempt_CheckCount DEFAULT (0);
GO
CREATE INDEX IX_PaymentAttempt_Reconciliation ON dbo.PaymentAttempt(NextCheckAt, PaymentAttemptID)
WHERE NextCheckAt IS NOT NULL;
