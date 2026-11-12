-- No historical capacity backfill: today's layout cannot establish yesterday's inventory.
ALTER TABLE dbo.Showtime ADD SalesCapacitySnapshot int NULL,CapacityCapturedAt datetime2(3) NULL,
    CapacityRoomID bigint NULL,CapacityGeneration int NOT NULL CONSTRAINT DF_Showtime_CapacityGeneration DEFAULT(0);
GO
ALTER TABLE dbo.Showtime ADD CONSTRAINT CK_Showtime_SalesCapacity CHECK(SalesCapacitySnapshot IS NULL OR SalesCapacitySnapshot>=0);
CREATE INDEX IX_PaymentAttempt_Receipt ON dbo.PaymentAttempt(SucceededAt,PaymentAttemptID) INCLUDE(BookingID,Amount) WHERE SucceededAt IS NOT NULL;
CREATE INDEX IX_Refund_Completed ON dbo.Refund(SucceededAt,RefundID) INCLUDE(Amount,Reason,PaymentAttemptID,Status) WHERE SucceededAt IS NOT NULL;
CREATE INDEX IX_Booking_Confirmed ON dbo.Booking(ConfirmedAt,BookingID) INCLUDE(ShowtimeID,ConfirmingPaymentAttemptID,HoldGeneration,Status) WHERE ConfirmedAt IS NOT NULL;
GO
