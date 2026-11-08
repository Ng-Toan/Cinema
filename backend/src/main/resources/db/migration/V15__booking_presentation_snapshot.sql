-- Do not fabricate historical snapshots. Legacy rows intentionally remain NULL.
ALTER TABLE dbo.Booking ADD MovieTitleSnapshot nvarchar(255) NULL, RoomNameSnapshot nvarchar(100) NULL;
GO
CREATE INDEX IX_Booking_Account_Created ON dbo.Booking(AccountID,CreatedAt DESC,BookingID DESC)
INCLUDE(ShowtimeID,Status);
