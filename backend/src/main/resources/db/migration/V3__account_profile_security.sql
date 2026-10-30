ALTER TABLE dbo.Account ADD SecurityVersion bigint NOT NULL CONSTRAINT DF_Account_SecurityVersion DEFAULT 0;
ALTER TABLE dbo.Account ADD AvatarUrl varchar(512) NULL;

-- Reset needs anonymous (decoy) challenges and one-use proofs tied to a security generation.
-- OtpChallenge requires AccountID and cannot represent this public contract.
CREATE TABLE dbo.PasswordResetChallenge (
    ChallengeID uniqueidentifier NOT NULL PRIMARY KEY,
    AccountID bigint NULL REFERENCES dbo.Account(AccountID),
    SecurityVersion bigint NOT NULL,
    NormalizedEmail nvarchar(254) NOT NULL,
    ClientIp varchar(64) NOT NULL,
    CodeHash varbinary(64) NOT NULL,
    ProofHash varbinary(64) NULL,
    Status varchar(12) NOT NULL,
    FailedAttempts int NOT NULL CONSTRAINT CK_Reset_Attempts CHECK (FailedAttempts BETWEEN 0 AND 5),
    CreatedAt datetime2(3) NOT NULL,
    ExpiresAt datetime2(3) NOT NULL,
    ResendAt datetime2(3) NOT NULL,
    ProofExpiresAt datetime2(3) NULL,
    CONSTRAINT CK_Reset_Status CHECK (Status IN ('SENDING','ACTIVE','VERIFIED','USED','INVALID','FAILED','UNKNOWN'))
);
CREATE INDEX IX_Reset_Email_Time ON dbo.PasswordResetChallenge(NormalizedEmail,CreatedAt);
CREATE INDEX IX_Reset_Ip_Time ON dbo.PasswordResetChallenge(ClientIp,CreatedAt);
CREATE UNIQUE INDEX IX_Reset_Proof ON dbo.PasswordResetChallenge(ProofHash) WHERE ProofHash IS NOT NULL;
