ALTER TABLE dbo.NewsArticle ADD
 Slug varchar(160) NOT NULL CONSTRAINT DF_News_Slug DEFAULT ('bai-viet-'+CONVERT(varchar(36),NEWID())),
 Category varchar(20) NOT NULL CONSTRAINT DF_News_Category DEFAULT 'CINEMA',
 Summary nvarchar(500) NOT NULL CONSTRAINT DF_News_Summary DEFAULT N'',
 IsFeatured bit NOT NULL CONSTRAINT DF_News_Featured DEFAULT 0,
 Version bigint NOT NULL CONSTRAINT DF_News_Version DEFAULT 0,
 SeedKey varchar(64) NULL;
GO
ALTER TABLE dbo.NewsArticle ADD CONSTRAINT CK_News_Category CHECK(Category IN ('MOVIES','CINEMA','INSIGHTS'));
CREATE UNIQUE INDEX UX_News_Slug ON dbo.NewsArticle(Slug);
CREATE UNIQUE INDEX UX_News_OneFeatured ON dbo.NewsArticle(IsFeatured) WHERE IsFeatured=1;
CREATE UNIQUE INDEX UX_News_SeedKey ON dbo.NewsArticle(SeedKey) WHERE SeedKey IS NOT NULL;
CREATE INDEX IX_News_Publication ON dbo.NewsArticle(Status,Category,PublishedAt DESC,NewsArticleID DESC);
GO
UPDATE dbo.NewsArticle SET PublishedAt=CreatedAt WHERE Status='PUBLISHED' AND PublishedAt IS NULL;
