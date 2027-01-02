-- Banco de teste do SAG para o PickWave System
-- Tabelas falsas, so com as colunas que a query do SagBoxReader usa.
-- Dados 100% inventados. Rodar uma vez no SQL Server de teste.

IF DB_ID('SAG_TESTE') IS NULL
    CREATE DATABASE SAG_TESTE;
GO

USE SAG_TESTE;
GO

IF OBJECT_ID('ABGEAPON') IS NOT NULL DROP TABLE ABGEAPON;
IF OBJECT_ID('ABGEPALE') IS NOT NULL DROP TABLE ABGEPALE;
IF OBJECT_ID('ABGELOCA') IS NOT NULL DROP TABLE ABGELOCA;
IF OBJECT_ID('POGEPROD') IS NOT NULL DROP TABLE POGEPROD;
GO

CREATE TABLE POGEPROD (
    CODIPROD INT PRIMARY KEY,
    INTEPROD VARCHAR(20),   -- codigo Sankhya
    APONPROD VARCHAR(20)    -- codigo apontamento / etiqueta
);

CREATE TABLE ABGELOCA (
    CODILOCA INT PRIMARY KEY,
    NOMELOCA VARCHAR(30)    -- endereco, ex.: CAM01R01A01A
);

CREATE TABLE ABGEPALE (
    CODIPALE VARCHAR(20) PRIMARY KEY,  -- etiqueta do palete (etiqueta mae)
    CODILOCA INT NULL                  -- posicao; NULL = sem endereco
);

CREATE TABLE ABGEAPON (
    CODIAPON VARCHAR(20) PRIMARY KEY,  -- etiqueta da caixa
    CODIPALE VARCHAR(20),              -- etiqueta mae
    CODIPROD INT,
    DTVLAPON DATE,                     -- data de validade
    PACOAPON INT,                      -- pacotes por caixa
    LIQUAPON DECIMAL(10,2),            -- peso liquido da caixa
    DATAINTE DATE,                     -- data de fabricacao
    PEMPAPON VARCHAR(10),              -- empresa
    BASIAPON DATE NULL                 -- baixa; NULL = caixa ativa
);
GO

INSERT INTO POGEPROD VALUES
    (1, '11046',  '11046'),   -- frango: Sankhya = apontamento
    (2, '200131', '5015'),    -- codigos diferentes, como no real
    (3, '200101', '5009');

INSERT INTO ABGELOCA VALUES
    (1, 'CAM01R01A01A'),
    (2, 'CAM01R01A02A'),
    (3, 'CAM02R05A01C'),
    (4, 'CAM04R06A03B');

INSERT INTO ABGEPALE VALUES
    ('900001', 1),
    ('900002', 2),
    ('900003', 3),
    ('900004', 4),
    ('900005', NULL);   -- palete sem endereco
GO

-- 20 caixas de frango C/8 no palete 900001, vencendo em 200 dias
DECLARE @i INT = 1;
WHILE @i <= 20
BEGIN
    INSERT INTO ABGEAPON VALUES (
        'CX' + RIGHT('000000' + CAST(@i AS VARCHAR), 6),
        '900001', 1, DATEADD(day, 200, GETDATE()), 8, 20.00,
        DATEADD(day, -165, GETDATE()), '1', NULL);
    SET @i += 1;
END

-- 30 caixas de 5015 no palete 900003, vencendo em 63 dias (perto do minimo)
SET @i = 101;
WHILE @i <= 130
BEGIN
    INSERT INTO ABGEAPON VALUES (
        'CX' + RIGHT('000000' + CAST(@i AS VARCHAR), 6),
        '900003', 2, DATEADD(day, 63, GETDATE()), NULL, 9.25,
        DATEADD(day, -27, GETDATE()), '1', NULL);
    SET @i += 1;
END

-- 15 caixas de 5009 no palete 900004, vencendo em 80 dias
SET @i = 201;
WHILE @i <= 215
BEGIN
    INSERT INTO ABGEAPON VALUES (
        'CX' + RIGHT('000000' + CAST(@i AS VARCHAR), 6),
        '900004', 3, DATEADD(day, 80, GETDATE()), NULL, 12.48,
        DATEADD(day, -10, GETDATE()), '1', NULL);
    SET @i += 1;
END

-- 5 caixas sem endereco no palete 900005
SET @i = 301;
WHILE @i <= 305
BEGIN
    INSERT INTO ABGEAPON VALUES (
        'CX' + RIGHT('000000' + CAST(@i AS VARCHAR), 6),
        '900005', 1, DATEADD(day, 150, GETDATE()), 7, 20.00,
        DATEADD(day, -215, GETDATE()), '1', NULL);
    SET @i += 1;
END

-- 1 caixa ja baixada: NAO pode aparecer na leitura
INSERT INTO ABGEAPON VALUES (
    'CX999999', '900001', 1, DATEADD(day, 200, GETDATE()), 8, 20.00,
    DATEADD(day, -165, GETDATE()), '1', GETDATE());
GO

-- Usuario so de leitura, como sera no servico
IF NOT EXISTS (SELECT 1 FROM sys.server_principals WHERE name = 'pickwave')
    CREATE LOGIN pickwave WITH PASSWORD = 'PickWave@2027';
GO
USE SAG_TESTE;
IF NOT EXISTS (SELECT 1 FROM sys.database_principals WHERE name = 'pickwave')
    CREATE USER pickwave FOR LOGIN pickwave;
GRANT SELECT ON ABGEAPON TO pickwave;
GRANT SELECT ON ABGEPALE TO pickwave;
GRANT SELECT ON ABGELOCA TO pickwave;
GRANT SELECT ON POGEPROD TO pickwave;
GO

SELECT COUNT(*) AS caixas_ativas FROM ABGEAPON WHERE BASIAPON IS NULL;
GO
