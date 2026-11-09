ALTER TABLE dbo.Notification ADD
 Title nvarchar(160) NOT NULL CONSTRAINT DF_Notification_Title DEFAULT N'Thông báo Cinema',
 TargetType varchar(16) NULL, TargetReference varchar(64) NULL,
 Category varchar(16) NOT NULL CONSTRAINT DF_Notification_Category DEFAULT 'TRANSACTIONS',
 NeedsAction bit NOT NULL CONSTRAINT DF_Notification_Action DEFAULT 0;
GO
ALTER TABLE dbo.Notification ADD CONSTRAINT CK_Notification_Category CHECK(Category IN ('TRANSACTIONS','REVIEWS'));
CREATE INDEX IX_Notification_Inbox ON dbo.Notification(AccountID,CreatedAt DESC,NotificationID DESC) INCLUDE(ReadAt,Category,NeedsAction);
CREATE INDEX IX_Notification_Unread ON dbo.Notification(AccountID,NotificationID) WHERE ReadAt IS NULL;
CREATE INDEX IX_Notification_Event ON dbo.Notification(SourceEventID) INCLUDE(AccountID);
-- No backfill of historical business events. Existing inbox rows remain unchanged.
