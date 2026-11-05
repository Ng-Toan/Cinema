ALTER TABLE dbo.Showtime DROP CONSTRAINT CK_Showtime_2;
ALTER TABLE dbo.Showtime WITH CHECK ADD CONSTRAINT CK_Showtime_Cleanup
    CHECK (CleanupMinutes IN (15, 30));

DECLARE @defaultName sysname;
SELECT @defaultName = dc.name
FROM sys.default_constraints dc
JOIN sys.columns c ON c.object_id = dc.parent_object_id AND c.column_id = dc.parent_column_id
WHERE dc.parent_object_id = OBJECT_ID(N'dbo.Showtime') AND c.name = N'CleanupMinutes';
IF @defaultName IS NOT NULL
BEGIN
    DECLARE @dropDefault nvarchar(300) = N'ALTER TABLE dbo.Showtime DROP CONSTRAINT ' + QUOTENAME(@defaultName);
    EXEC sys.sp_executesql @dropDefault;
END;
ALTER TABLE dbo.Showtime ADD CONSTRAINT DF_Showtime_Cleanup DEFAULT (30) FOR CleanupMinutes;

ALTER TABLE dbo.Showtime ADD Version bigint NOT NULL CONSTRAINT DF_Showtime_Version DEFAULT (0),
    CancellationReason nvarchar(1000) NULL;
