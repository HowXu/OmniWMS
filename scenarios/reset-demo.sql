-- 仅针对临时 inventory_bench 库。显式限定所有表名，不使用开发库 inventory。
START TRANSACTION;
DELETE FROM inventory_bench.stock_movement;
DELETE FROM inventory_bench.reservation;
INSERT INTO inventory_bench.warehouse (id, code, name) VALUES (1,'A','A'), (2,'B','B')
    ON DUPLICATE KEY UPDATE id=warehouse.id;
INSERT INTO inventory_bench.warehouse_location (id,warehouse_id,code) VALUES (11,1,'01'), (22,2,'01')
    ON DUPLICATE KEY UPDATE id=warehouse_location.id;
INSERT INTO inventory_bench.sku (id,code,barcode,name,unit) VALUES (21,'BOX','001','箱','件')
    ON DUPLICATE KEY UPDATE id=sku.id;
INSERT INTO inventory_bench.stock_balance (warehouse_id,location_id,sku_id,on_hand,reserved)
    VALUES (1,11,21,10,0),(2,22,21,5,0)
    ON DUPLICATE KEY UPDATE on_hand=IF(warehouse_id=1,10,5), reserved=0;
COMMIT;
