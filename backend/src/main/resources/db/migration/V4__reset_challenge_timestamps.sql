ALTER TABLE dbo.PasswordResetChallenge ADD CONSTRAINT DF_Reset_CreatedAt DEFAULT SYSUTCDATETIME() FOR CreatedAt;
ALTER TABLE dbo.PasswordResetChallenge ADD UpdatedAt datetime2(3) NOT NULL CONSTRAINT DF_Reset_UpdatedAt DEFAULT SYSUTCDATETIME();
GO
CREATE TRIGGER dbo.TR_PasswordResetChallenge_UpdatedAt ON dbo.PasswordResetChallenge AFTER UPDATE AS
BEGIN
    SET NOCOUNT ON;
    IF TRIGGER_NESTLEVEL()>1 RETURN;
    UPDATE c SET UpdatedAt=SYSUTCDATETIME() FROM dbo.PasswordResetChallenge c JOIN inserted i ON c.ChallengeID=i.ChallengeID;
END;
