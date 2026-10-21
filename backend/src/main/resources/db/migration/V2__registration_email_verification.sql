ALTER TABLE dbo.Account ADD DateOfBirth date NULL;
GO
-- Separate pre-account registration data preserves account/reset OTP semantics in V1.
CREATE TABLE dbo.RegistrationChallenge (
 ChallengeID uniqueidentifier NOT NULL CONSTRAINT PK_RegistrationChallenge PRIMARY KEY,
 NormalizedEmail nvarchar(254) NOT NULL,
 ClientIP varchar(45) NOT NULL,
 Purpose varchar(12) NOT NULL CONSTRAINT CK_RegistrationChallenge_Purpose CHECK (Purpose='REGISTER'),
 Status varchar(12) NOT NULL CONSTRAINT CK_RegistrationChallenge_Status CHECK (Status IN ('SENDING','ACTIVE','VERIFIED','USED','INVALIDATED','FAILED','UNKNOWN')),
 CodeHash varbinary(32) NOT NULL,
 FailedAttempts int NOT NULL CONSTRAINT CK_RegistrationChallenge_Attempts CHECK (FailedAttempts BETWEEN 0 AND 5),
 ExpiresAt datetime2(3) NOT NULL,
 ResendAt datetime2(3) NOT NULL,
 TokenHash varbinary(32) NULL,
 VerificationExpiresAt datetime2(3) NULL,
 CreatedAt datetime2(3) NOT NULL CONSTRAINT DF_RegistrationChallenge_CreatedAt DEFAULT SYSUTCDATETIME(),
 UpdatedAt datetime2(3) NOT NULL CONSTRAINT DF_RegistrationChallenge_UpdatedAt DEFAULT SYSUTCDATETIME(),
 CONSTRAINT CK_RegistrationChallenge_Verification CHECK
  ((Status IN ('VERIFIED','USED') AND TokenHash IS NOT NULL AND VerificationExpiresAt IS NOT NULL)
   OR Status NOT IN ('VERIFIED','USED'))
);
CREATE INDEX IX_RegistrationChallenge_EmailTime ON dbo.RegistrationChallenge(NormalizedEmail,CreatedAt) INCLUDE (ResendAt);
CREATE INDEX IX_RegistrationChallenge_IPTime ON dbo.RegistrationChallenge(ClientIP,CreatedAt);
CREATE UNIQUE INDEX UX_RegistrationChallenge_Token ON dbo.RegistrationChallenge(TokenHash) WHERE TokenHash IS NOT NULL;
GO
