-- Add a master catalog for warehouse BIN/Rack locations.
-- Run after 20261130_01__workflow_extensions_and_refresh_tokens.sql (warehouse_zones).

CREATE TABLE warehouse_locations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    location_code VARCHAR(50) NOT NULL,
    zone_id BIGINT NOT NULL,
    rack_code VARCHAR(10) NOT NULL,
    shelf_code VARCHAR(10) NOT NULL,
    bin_code VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_warehouse_locations_code (location_code),
    UNIQUE KEY uk_warehouse_locations_parts (zone_id, rack_code, shelf_code, bin_code),
    KEY ix_warehouse_locations_zone_status (zone_id, status),
    CONSTRAINT fk_warehouse_locations_zone FOREIGN KEY (zone_id) REFERENCES warehouse_zones(id),
    CONSTRAINT chk_warehouse_locations_status CHECK (status IN ('ACTIVE','INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT IGNORE INTO warehouse_locations (location_code, zone_id, rack_code, shelf_code, bin_code, status)
SELECT sample.location_code, zone.id, sample.rack_code, sample.shelf_code, sample.bin_code, 'ACTIVE'
FROM (
    SELECT 'A' AS zone_code, 'ZA-R01-S01-B01' AS location_code, 'R01' AS rack_code, 'S01' AS shelf_code, 'B01' AS bin_code
    UNION ALL SELECT 'A', 'ZA-R01-S01-B02', 'R01', 'S01', 'B02'
    UNION ALL SELECT 'A', 'ZA-R01-S02-B01', 'R01', 'S02', 'B01'
    UNION ALL SELECT 'A', 'ZA-R02-S01-B01', 'R02', 'S01', 'B01'
    UNION ALL SELECT 'A', 'ZA-R02-S02-B01', 'R02', 'S02', 'B01'
    UNION ALL SELECT 'B', 'ZB-R01-S01-B01', 'R01', 'S01', 'B01'
    UNION ALL SELECT 'B', 'ZB-R01-S02-B01', 'R01', 'S02', 'B01'
    UNION ALL SELECT 'B', 'ZB-R02-S01-B01', 'R02', 'S01', 'B01'
    UNION ALL SELECT 'C', 'ZC-R01-S01-B01', 'R01', 'S01', 'B01'
    UNION ALL SELECT 'C', 'ZC-R01-S02-B01', 'R01', 'S02', 'B01'
) AS sample
JOIN warehouse_zones zone ON zone.zone_code = sample.zone_code;
