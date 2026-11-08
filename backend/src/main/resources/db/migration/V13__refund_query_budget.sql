ALTER TABLE dbo.Refund ADD AutoQueryCount int NOT NULL
    CONSTRAINT DF_Refund_AutoQueryCount DEFAULT (0),
    CONSTRAINT CK_Refund_AutoQueryCount CHECK (AutoQueryCount>=0);
