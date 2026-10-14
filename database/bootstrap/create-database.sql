-- This file creates only the database/logins/users, never application tables.
SET ANSI_NULLS ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET QUOTED_IDENTIFIER ON;
SET NUMERIC_ROUNDABORT OFF;
GO
IF DB_ID(N'{{Database}}') IS NULL
    EXEC(N'CREATE DATABASE [{{Database}}]');
GO
ALTER DATABASE [{{Database}}] SET COMPATIBILITY_LEVEL = 170;
ALTER DATABASE [{{Database}}] SET ANSI_NULLS ON;
ALTER DATABASE [{{Database}}] SET ANSI_PADDING ON;
ALTER DATABASE [{{Database}}] SET ANSI_WARNINGS ON;
ALTER DATABASE [{{Database}}] SET ARITHABORT ON;
ALTER DATABASE [{{Database}}] SET CONCAT_NULL_YIELDS_NULL ON;
ALTER DATABASE [{{Database}}] SET QUOTED_IDENTIFIER ON;
ALTER DATABASE [{{Database}}] SET NUMERIC_ROUNDABORT OFF;
GO
IF SUSER_ID(N'{{MigrationLogin}}') IS NULL
    CREATE LOGIN [{{MigrationLogin}}] WITH PASSWORD = N'{{MigrationPassword}}', CHECK_POLICY = ON;
IF SUSER_ID(N'{{AppLogin}}') IS NULL
    CREATE LOGIN [{{AppLogin}}] WITH PASSWORD = N'{{AppPassword}}', CHECK_POLICY = ON;
GO
USE [{{Database}}];
GO
IF USER_ID(N'{{MigrationLogin}}') IS NULL CREATE USER [{{MigrationLogin}}] FOR LOGIN [{{MigrationLogin}}];
IF USER_ID(N'{{AppLogin}}') IS NULL CREATE USER [{{AppLogin}}] FOR LOGIN [{{AppLogin}}];
ALTER ROLE db_ddladmin ADD MEMBER [{{MigrationLogin}}];
ALTER ROLE db_datareader ADD MEMBER [{{MigrationLogin}}];
ALTER ROLE db_datawriter ADD MEMBER [{{MigrationLogin}}];
GRANT REFERENCES ON SCHEMA::dbo TO [{{MigrationLogin}}];
ALTER ROLE db_datareader ADD MEMBER [{{AppLogin}}];
ALTER ROLE db_datawriter ADD MEMBER [{{AppLogin}}];
DENY ALTER ON SCHEMA::dbo TO [{{AppLogin}}];
GO
