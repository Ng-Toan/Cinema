-- A seat snapshot keeps the original room (FK_ShowtimeSeat_13).
-- Only inventory for the current showtime room is available to new bookings.
ALTER TABLE dbo.ShowtimeSeat DROP CONSTRAINT FK_ShowtimeSeat_12;
ALTER TABLE dbo.ShowtimeSeat WITH CHECK ADD CONSTRAINT FK_ShowtimeSeat_Showtime
    FOREIGN KEY (ShowtimeID) REFERENCES dbo.Showtime (ShowtimeID);
