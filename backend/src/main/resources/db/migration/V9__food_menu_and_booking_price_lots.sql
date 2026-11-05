ALTER TABLE dbo.FoodProduct ADD Category varchar(8) NULL, MenuCode varchar(40) NULL;
GO
ALTER TABLE dbo.FoodProduct ADD CONSTRAINT CK_FoodProduct_Category CHECK (Category IN ('POPCORN','DRINK','COMBO'));
CREATE UNIQUE INDEX UX_FoodProduct_MenuCode ON dbo.FoodProduct(MenuCode) WHERE MenuCode IS NOT NULL;

ALTER TABLE dbo.BookingFood DROP CONSTRAINT UQ_BookingFood_1;
CREATE INDEX IX_BookingFood_Booking_Product ON dbo.BookingFood(BookingID,FoodProductID,BookingFoodID);
ALTER TABLE dbo.Booking ADD FoodRevision bigint NOT NULL CONSTRAINT DF_Booking_FoodRevision DEFAULT (0);
GO

DECLARE @Menu TABLE (Code varchar(40), Name nvarchar(150), Category varchar(8), Description nvarchar(1000), Price decimal(18,2));
INSERT @Menu VALUES
 ('sweet-popcorn-large',N'Bắp ngọt lớn','POPCORN',N'1 phần',55000),
 ('soft-drink-large',N'Nước ngọt lớn','DRINK',N'1 ly',35000),
 ('bottled-water',N'Nước suối','DRINK',N'1 chai',20000),
 ('combo-solo',N'Combo Solo','COMBO',N'1 bắp ngọt lớn + 1 nước ngọt lớn',80000),
 ('combo-couple',N'Combo Couple','COMBO',N'1 bắp ngọt lớn + 2 nước ngọt lớn',110000),
 ('combo-group',N'Combo Nhóm','COMBO',N'2 bắp ngọt lớn + 4 nước ngọt lớn',205000);

UPDATE f SET MenuCode=v.Code, Category=COALESCE(f.Category,v.Category)
FROM @Menu v
CROSS APPLY (SELECT MIN(FoodProductID) AS ID FROM dbo.FoodProduct WHERE Name=v.Name AND MenuCode IS NULL) m
JOIN dbo.FoodProduct f ON f.FoodProductID=m.ID
WHERE NOT EXISTS (SELECT 1 FROM dbo.FoodProduct existing WHERE existing.MenuCode=v.Code);

INSERT dbo.FoodProduct(MenuCode,Name,Category,Description,CurrentPrice,Status)
SELECT v.Code,v.Name,v.Category,v.Description,v.Price,'AVAILABLE'
FROM @Menu v
WHERE NOT EXISTS (SELECT 1 FROM dbo.FoodProduct f WHERE f.MenuCode=v.Code OR f.Name=v.Name);
