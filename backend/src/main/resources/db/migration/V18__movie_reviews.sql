-- Preserve existing reviews; fail explicitly instead of deleting duplicate history.
IF EXISTS (SELECT AccountID,MovieID FROM dbo.Review WHERE Status<>'DELETED' GROUP BY AccountID,MovieID HAVING COUNT(*)>1)
 THROW 51018,'Duplicate active movie reviews require manual reconciliation before migration.',1;
GO
ALTER TABLE dbo.Review DROP CONSTRAINT UQ_Review_1;
CREATE UNIQUE INDEX UX_Review_ActiveAuthorMovie ON dbo.Review(AccountID,MovieID) WHERE Status<>'DELETED';
ALTER TABLE dbo.Review ADD EditedAt datetime2(3) NULL, ModeratedAt datetime2(3) NULL, ModeratedBy bigint NULL,
 Version bigint NOT NULL CONSTRAINT DF_Review_Version DEFAULT 0;
ALTER TABLE dbo.Review ADD CONSTRAINT FK_Review_Moderator FOREIGN KEY(ModeratedBy) REFERENCES dbo.Account(AccountID);
CREATE INDEX IX_Review_PublicPage ON dbo.Review(MovieID,Status,CreatedAt DESC,ReviewID DESC) INCLUDE(Rating,AccountID);
