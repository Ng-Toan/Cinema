ALTER TABLE dbo.Movie ALTER COLUMN DurationMinutes int NULL;
ALTER TABLE dbo.Movie ALTER COLUMN AgeRating varchar(10) NULL;
ALTER TABLE dbo.Movie ADD ReleaseDate date NULL, Director nvarchar(200) NULL,
Country nvarchar(100) NULL, Language nvarchar(100) NULL, BackdropUrl nvarchar(1000) NULL,
TrailerVideoId varchar(11) NULL, Version bigint NOT NULL CONSTRAINT DF_Movie_Version DEFAULT 0;
GO
-- Existing column collation matches the unique constraint. Preserve IDs and all relationships.
INSERT INTO dbo.Genre (Name) SELECT seed.Name FROM (VALUES
(N'Hành động'),
(N'Phiêu lưu'),
(N'Hoạt hình'),
(N'Hài'),
(N'Tâm lý'),
(N'Tình cảm'),
(N'Gia đình'),
(N'Kinh dị'),
(N'Giật gân'),
(N'Bí ẩn'),
(N'Tội phạm'),
(N'Khoa học viễn tưởng'),
(N'Kỳ ảo'),
(N'Lịch sử'),
(N'Chiến tranh'),
(N'Tiểu sử'),
(N'Tài liệu'),
(N'Âm nhạc'),
(N'Nhạc kịch'),
(N'Thể thao')) seed(Name)
WHERE NOT EXISTS (SELECT 1 FROM dbo.Genre g WHERE LTRIM(RTRIM(g.Name))=seed.Name);
GO
CREATE INDEX IX_Movie_Publication_Release ON dbo.Movie(Status,ReleaseDate,MovieID);
CREATE TABLE dbo.MovieAsset (
 AssetKey varchar(36) NOT NULL CONSTRAINT PK_MovieAsset PRIMARY KEY,
 OwnerAccountID bigint NOT NULL CONSTRAINT FK_MovieAsset_Account REFERENCES dbo.Account(AccountID),
 CreatedAt datetime2(3) NOT NULL CONSTRAINT DF_MovieAsset_CreatedAt DEFAULT SYSUTCDATETIME()
);
