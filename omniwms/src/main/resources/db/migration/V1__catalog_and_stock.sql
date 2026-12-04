CREATE TABLE warehouse (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE warehouse_location (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    warehouse_id BIGINT NOT NULL,
    code VARCHAR(32) NOT NULL,

    -- A 仓和 B 仓都可以有 A-01，但同一个仓不能有两个 A-01。
    UNIQUE KEY uk_location_code (warehouse_id, code),
    UNIQUE KEY uk_location_owner (warehouse_id, id),
    FOREIGN KEY (warehouse_id) REFERENCES warehouse (id)
) ENGINE = InnoDB;

CREATE TABLE sku (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    code VARCHAR(64) NOT NULL UNIQUE,
    barcode VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(128) NOT NULL,
    unit VARCHAR(16) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE stock_balance (
    warehouse_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    on_hand INT NOT NULL DEFAULT 0,
    reserved INT NOT NULL DEFAULT 0,

    PRIMARY KEY (warehouse_id, location_id, sku_id),
    FOREIGN KEY (warehouse_id, location_id)
    REFERENCES warehouse_location (warehouse_id, id),
    FOREIGN KEY (sku_id) REFERENCES sku (id),
    CONSTRAINT ck_stock_quantity CHECK (reserved >= 0 AND on_hand >= reserved)
) ENGINE = InnoDB;
