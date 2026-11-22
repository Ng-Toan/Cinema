ALTER TABLE dbo.Booking ADD ConfirmingPaymentAttemptID bigint NULL
    CONSTRAINT FK_Booking_ConfirmingPayment REFERENCES dbo.PaymentAttempt(PaymentAttemptID);
GO
UPDATE b SET ConfirmingPaymentAttemptID=p.PaymentAttemptID
FROM dbo.Booking b
CROSS APPLY (
    SELECT TOP (1) p.PaymentAttemptID FROM dbo.PaymentAttempt p
    WHERE p.BookingID=b.BookingID AND p.Status='SUCCEEDED'
      AND NOT EXISTS (SELECT 1 FROM dbo.Refund r WHERE r.PaymentAttemptID=p.PaymentAttemptID
                      AND r.Reason IN ('LATE_PAYMENT','EXCESS_PAYMENT'))
    ORDER BY p.SucceededAt,p.PaymentAttemptID
) p
WHERE b.ConfirmedAt IS NOT NULL;
GO
ALTER TABLE dbo.RefundAttempt ADD RequestReference varchar(32) NULL;
CREATE INDEX IX_Refund_Work ON dbo.Refund(Status,NextCheckAt,RefundID);
GO
CREATE VIEW dbo.RevenueEvent AS
SELECT p.PaymentAttemptID, CAST(NULL AS bigint) AS RefundID, 'SALE' AS EventType, p.Amount,
    p.SucceededAt AS OccurredAt, CONVERT(date,DATEADD(hour,7,p.SucceededAt)) AS VietnamDate
FROM dbo.Booking b JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=b.ConfirmingPaymentAttemptID
WHERE p.Status='SUCCEEDED'
UNION ALL
SELECT p.PaymentAttemptID,r.RefundID,'ORDER_REFUND',-r.Amount,r.SucceededAt,
    CONVERT(date,DATEADD(hour,7,r.SucceededAt))
FROM dbo.Refund r JOIN dbo.PaymentAttempt p ON p.PaymentAttemptID=r.PaymentAttemptID
JOIN dbo.Booking b ON b.ConfirmingPaymentAttemptID=p.PaymentAttemptID
WHERE r.Status='SUCCEEDED' AND r.Reason='CUSTOMER_CANCEL';
