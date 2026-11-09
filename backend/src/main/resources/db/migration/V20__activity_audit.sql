ALTER TABLE dbo.AuditRecord ADD
    ActorNameSnapshot nvarchar(200) NULL,
    ActorKind varchar(16) NULL,
    TargetNameSnapshot nvarchar(200) NULL,
    FunctionGroup varchar(32) NULL,
    Outcome varchar(16) NULL,
    Changes nvarchar(max) NULL;
GO
ALTER TABLE dbo.AuditRecord ADD CONSTRAINT CK_AuditRecord_Changes CHECK (Changes IS NULL OR ISJSON(Changes)=1);
CREATE INDEX IX_AuditRecord_Inbox ON dbo.AuditRecord(OccurredAt DESC,AuditRecordID DESC)
    INCLUDE(Action,TargetType,ActorAccountID,FunctionGroup,ActorKind,Outcome);
GO
