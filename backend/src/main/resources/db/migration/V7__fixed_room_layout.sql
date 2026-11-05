DECLARE @layout TABLE (
    RoomName nvarchar(100), RowLabel nvarchar(10), SeatNumber int,
    SeatCode nvarchar(10), TypeName nvarchar(50), CoupleStart int,
    PRIMARY KEY (RoomName, RowLabel, SeatNumber)
);

WITH Numbers AS (
    SELECT n FROM (VALUES (1),(2),(3),(4),(5),(6),(7),(8),(9),(10),
        (11),(12),(13),(14),(15),(16),(17),(18),(19),(20)) x(n)
), Positions AS (
    SELECT CONCAT(N'Phòng 0', r.n) RoomName, a.n RowNumber, s.n SeatNumber,
        CASE WHEN r.n <= 2 THEN 10 WHEN r.n <= 5 THEN 9 ELSE 7 END LastRow,
        CASE WHEN r.n <= 2 THEN 48 WHEN r.n <= 5 THEN 40 ELSE 18 END VipLayout
    FROM Numbers r CROSS JOIN Numbers a CROSS JOIN Numbers s
    WHERE r.n <= 7
      AND a.n <= CASE WHEN r.n <= 2 THEN 10 WHEN r.n <= 5 THEN 9 ELSE 7 END
      AND s.n <= CASE WHEN r.n <= 2 THEN 20 WHEN r.n <= 5 THEN 16 ELSE 12 END
), Classified AS (
    SELECT *, CASE
        WHEN RowNumber <> LastRow THEN NULL
        WHEN LastRow <> 9 THEN SeatNumber - (SeatNumber - 1) % 2
        WHEN SeatNumber BETWEEN 2 AND 15 THEN SeatNumber - SeatNumber % 2
    END CoupleStart
    FROM Positions
)
INSERT INTO @layout
SELECT RoomName, CHAR(64 + RowNumber), SeatNumber,
    CONCAT(CHAR(64 + RowNumber), RIGHT(CONCAT('0', SeatNumber), 2)),
    CASE WHEN CoupleStart IS NOT NULL THEN N'Đôi'
        WHEN VipLayout = 48 AND RowNumber BETWEEN 5 AND 8 AND SeatNumber BETWEEN 5 AND 16 THEN N'VIP'
        WHEN VipLayout = 40 AND RowNumber BETWEEN 4 AND 7 AND SeatNumber BETWEEN 4 AND 13 THEN N'VIP'
        WHEN VipLayout = 18 AND RowNumber BETWEEN 4 AND 6 AND SeatNumber BETWEEN 4 AND 9 THEN N'VIP'
        ELSE N'Thường' END,
    CoupleStart
FROM Classified;

INSERT INTO dbo.SeatType(Name)
SELECT wanted.Name FROM (VALUES (N'Thường'), (N'VIP'), (N'Đôi')) wanted(Name)
WHERE NOT EXISTS (SELECT 1 FROM dbo.SeatType t WHERE t.Name = wanted.Name);

INSERT INTO dbo.Room(Name, Status)
SELECT DISTINCT l.RoomName, 'ACTIVE' FROM @layout l
WHERE NOT EXISTS (SELECT 1 FROM dbo.Room r WHERE r.Name = l.RoomName);

IF EXISTS (
    SELECT 1 FROM dbo.Seat s JOIN dbo.Room r ON r.RoomID = s.RoomID
    JOIN dbo.SeatType t ON t.SeatTypeID = s.SeatTypeID
    WHERE r.Name IN (SELECT RoomName FROM @layout)
      AND NOT EXISTS (
        SELECT 1 FROM @layout l WHERE l.RoomName = r.Name AND l.RowLabel = s.RowLabel
          AND l.SeatNumber = s.SeatNumber AND l.SeatCode = s.SeatCode AND l.TypeName = t.Name
      )
)
    THROW 51007, 'Existing room seats conflict with the fixed layout. Review the existing seat IDs and references before migrating.', 1;

INSERT INTO dbo.Seat(RoomID, SeatTypeID, SeatCode, RowLabel, SeatNumber, Status)
SELECT r.RoomID, t.SeatTypeID, l.SeatCode, l.RowLabel, l.SeatNumber, 'ACTIVE'
FROM @layout l JOIN dbo.Room r ON r.Name = l.RoomName
JOIN dbo.SeatType t ON t.Name = l.TypeName
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.Seat s WHERE s.RoomID = r.RoomID AND s.RowLabel = l.RowLabel AND s.SeatNumber = l.SeatNumber
);

CREATE TABLE dbo.RoomCouple (
    FirstSeatID bigint NOT NULL PRIMARY KEY REFERENCES dbo.Seat(SeatID),
    SecondSeatID bigint NOT NULL UNIQUE REFERENCES dbo.Seat(SeatID),
    CONSTRAINT CK_RoomCouple_Distinct CHECK (FirstSeatID <> SecondSeatID)
);

INSERT INTO dbo.RoomCouple(FirstSeatID, SecondSeatID)
SELECT firstSeat.SeatID, secondSeat.SeatID
FROM @layout l JOIN dbo.Room r ON r.Name = l.RoomName
JOIN dbo.Seat firstSeat ON firstSeat.RoomID = r.RoomID AND firstSeat.SeatCode = l.SeatCode
JOIN dbo.Seat secondSeat ON secondSeat.RoomID = r.RoomID AND secondSeat.RowLabel = l.RowLabel
    AND secondSeat.SeatNumber = l.SeatNumber + 1
WHERE l.SeatNumber = l.CoupleStart;
