-- Danh mục phương tiện để chọn khi đăng ký/tiếp nhận phiếu nhập kho.
-- Chạy một lần trên warehouse_db trước khi triển khai Backend mới.

CREATE TABLE transport_vehicles (
    id BIGINT NOT NULL AUTO_INCREMENT,
    plate_number VARCHAR(20) NOT NULL,
    vehicle_type VARCHAR(40) NOT NULL,
    carrier_name VARCHAR(120) NOT NULL,
    capacity_tons DECIMAL(6,2) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_transport_vehicles_plate (plate_number),
    KEY ix_transport_vehicles_status_plate (status, plate_number),
    CONSTRAINT chk_transport_vehicles_status CHECK (status IN ('ACTIVE','INACTIVE')),
    CONSTRAINT chk_transport_vehicles_capacity CHECK (capacity_tons IS NULL OR capacity_tons >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Đưa các biển số đã dùng trong phiếu cũ vào danh mục để giữ liên kết lịch sử.
INSERT IGNORE INTO transport_vehicles (plate_number, vehicle_type, carrier_name, status)
SELECT DISTINCT TRIM(vehicle_plate), COALESCE(NULLIF(TRIM(vehicle_type), ''), 'Xe tải'), 'Đơn vị vận tải chưa phân loại', 'ACTIVE'
FROM inbound_receipts
WHERE vehicle_plate IS NOT NULL AND TRIM(vehicle_plate) NOT IN ('', '—', '-');

-- Mười phương tiện mẫu cho kho phát triển/thử nghiệm.
INSERT IGNORE INTO transport_vehicles (plate_number, vehicle_type, carrier_name, capacity_tons, status) VALUES
('51D-123.45', 'Xe tải 1.5 tấn', 'Vận tải Tân Bình', 1.50, 'ACTIVE'),
('51D-234.56', 'Xe tải 2.5 tấn', 'Vận tải Tân Bình', 2.50, 'ACTIVE'),
('51D-345.67', 'Xe tải 3.5 tấn', 'Vận tải Sài Gòn', 3.50, 'ACTIVE'),
('51D-456.78', 'Xe tải 5 tấn', 'Vận tải Sài Gòn', 5.00, 'ACTIVE'),
('50H-567.89', 'Xe tải 8 tấn', 'Vận tải Miền Nam', 8.00, 'ACTIVE'),
('50H-678.90', 'Xe tải 10 tấn', 'Vận tải Miền Nam', 10.00, 'ACTIVE'),
('51C-789.01', 'Xe tải van 1 tấn', 'Giao nhận Nhanh', 1.00, 'ACTIVE'),
('51C-890.12', 'Xe tải lạnh 2 tấn', 'Vận tải Lạnh Việt', 2.00, 'ACTIVE'),
('50H-901.23', 'Xe tải thùng 15 tấn', 'Vận tải Miền Nam', 15.00, 'ACTIVE'),
('51D-012.34', 'Xe tải mui bạt 3.5 tấn', 'Vận tải Tân Bình', 3.50, 'ACTIVE');

ALTER TABLE inbound_receipts
    ADD COLUMN vehicle_id BIGINT NULL AFTER vehicle_plate,
    ADD KEY ix_inbound_receipts_vehicle (vehicle_id),
    ADD CONSTRAINT fk_inbound_receipts_vehicle FOREIGN KEY (vehicle_id) REFERENCES transport_vehicles(id) ON DELETE SET NULL;

UPDATE inbound_receipts r
JOIN transport_vehicles v
  ON UPPER(TRIM(v.plate_number)) COLLATE utf8mb4_0900_ai_ci
   = UPPER(TRIM(r.vehicle_plate)) COLLATE utf8mb4_0900_ai_ci
SET r.vehicle_id = v.id
WHERE r.id > 0
  AND r.vehicle_plate IS NOT NULL
  AND TRIM(r.vehicle_plate) NOT IN ('', '—', '-');
