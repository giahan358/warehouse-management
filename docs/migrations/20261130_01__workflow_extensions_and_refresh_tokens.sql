-- WMS workflow extension migration for MySQL 8.0+
-- Run once against the target warehouse_db before deploying code that reads these columns/tables.
-- Demo rows are deliberately INACTIVE and do not affect live billing or stock.

ALTER TABLE products
    ADD COLUMN weight_kg DECIMAL(10,3) NULL,
    ADD COLUMN units_per_pallet INT NULL,
    ADD COLUMN pallet_tiers SMALLINT NULL,
    ADD COLUMN master_carton_description VARCHAR(255) NULL,
    ADD COLUMN preferred_zone_id BIGINT NULL,
    ADD COLUMN track_expiry BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN expiry_warning_days SMALLINT NULL,
    ADD COLUMN is_fragile BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN min_stock_quantity DECIMAL(12,3) NULL,
    ADD COLUMN max_stock_quantity DECIMAL(12,3) NULL;

CREATE TABLE warehouse_zones (
    id BIGINT NOT NULL AUTO_INCREMENT,
    zone_code VARCHAR(30) NOT NULL,
    name VARCHAR(120) NOT NULL,
    capacity_m3 DECIMAL(12,3) NOT NULL,
    storage_condition VARCHAR(100) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT NULL,
    updated_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_warehouse_zones_code (zone_code),
    CONSTRAINT fk_warehouse_zones_created_by FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT fk_warehouse_zones_updated_by FOREIGN KEY (updated_by) REFERENCES users(id),
    CONSTRAINT chk_warehouse_zones_capacity CHECK (capacity_m3 >= 0),
    CONSTRAINT chk_warehouse_zones_status CHECK (status IN ('ACTIVE','INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE warehouse_zone_categories (
    zone_id BIGINT NOT NULL,
    category VARCHAR(30) NOT NULL,
    PRIMARY KEY (zone_id, category),
    CONSTRAINT fk_zone_categories_zone FOREIGN KEY (zone_id) REFERENCES warehouse_zones(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE products
    ADD KEY ix_products_preferred_zone (preferred_zone_id),
    ADD CONSTRAINT fk_products_preferred_zone FOREIGN KEY (preferred_zone_id) REFERENCES warehouse_zones(id);

ALTER TABLE inventory
    ADD COLUMN zone_id BIGINT NULL,
    ADD KEY ix_inventory_zone_location (zone_id, location_code),
    ADD CONSTRAINT fk_inventory_zone FOREIGN KEY (zone_id) REFERENCES warehouse_zones(id);

ALTER TABLE inbound_receipts ADD COLUMN vehicle_type VARCHAR(40) NULL;

CREATE TABLE inventory_movements (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    inventory_id BIGINT NOT NULL,
    inventory_lot_id BIGINT NULL,
    movement_type VARCHAR(30) NOT NULL,
    quantity_delta DECIMAL(12,3) NOT NULL,
    quantity_before DECIMAL(12,3) NOT NULL,
    quantity_after DECIMAL(12,3) NOT NULL,
    location_from VARCHAR(50) NULL,
    location_to VARCHAR(50) NULL,
    reference_type VARCHAR(30) NULL,
    reference_id BIGINT NULL,
    actor_user_id BIGINT NULL,
    note VARCHAR(1000) NULL,
    occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY ix_movements_product_time (product_id, occurred_at),
    KEY ix_movements_customer_time (customer_id, occurred_at),
    KEY ix_movements_reference (reference_type, reference_id),
    CONSTRAINT fk_movements_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_movements_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT fk_movements_inventory FOREIGN KEY (inventory_id) REFERENCES inventory(id),
    CONSTRAINT fk_movements_actor FOREIGN KEY (actor_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inventory_audits (
    id BIGINT NOT NULL AUTO_INCREMENT,
    audit_code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    scope VARCHAR(20) NOT NULL,
    zone_id BIGINT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    created_by BIGINT NOT NULL,
    assigned_to BIGINT NULL,
    started_at DATETIME NULL,
    confirmed_by BIGINT NULL,
    confirmed_at DATETIME NULL,
    cancelled_by BIGINT NULL,
    cancel_reason VARCHAR(1000) NULL,
    note VARCHAR(1000) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id), UNIQUE KEY uk_inventory_audits_code (audit_code),
    KEY ix_inventory_audits_status (status, created_at),
    CONSTRAINT fk_audits_zone FOREIGN KEY (zone_id) REFERENCES warehouse_zones(id),
    CONSTRAINT fk_audits_created_by FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT fk_audits_assigned_to FOREIGN KEY (assigned_to) REFERENCES users(id),
    CONSTRAINT fk_audits_confirmed_by FOREIGN KEY (confirmed_by) REFERENCES users(id),
    CONSTRAINT fk_audits_cancelled_by FOREIGN KEY (cancelled_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inventory_audit_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    audit_id BIGINT NOT NULL,
    inventory_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    system_quantity DECIMAL(12,3) NOT NULL,
    counted_quantity DECIMAL(12,3) NULL,
    variance DECIMAL(12,3) NULL,
    note TEXT NULL,
    counted_by BIGINT NULL,
    counted_at DATETIME NULL,
    PRIMARY KEY (id), UNIQUE KEY uk_audit_inventory (audit_id, inventory_id),
    CONSTRAINT fk_audit_items_audit FOREIGN KEY (audit_id) REFERENCES inventory_audits(id),
    CONSTRAINT fk_audit_items_inventory FOREIGN KEY (inventory_id) REFERENCES inventory(id),
    CONSTRAINT fk_audit_items_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT fk_audit_items_user FOREIGN KEY (counted_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inventory_lots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    inbound_receipt_item_id BIGINT NULL,
    lot_code VARCHAR(80) NULL,
    manufactured_at DATE NULL,
    expiry_date DATE NULL,
    quantity_received DECIMAL(12,3) NOT NULL,
    quantity_on_hand DECIMAL(12,3) NOT NULL,
    allocated_quantity DECIMAL(12,3) NOT NULL DEFAULT 0,
    location_code VARCHAR(50) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id), KEY ix_lots_product_expiry (product_id, expiry_date),
    KEY ix_lots_customer_product (customer_id, product_id),
    CONSTRAINT fk_lots_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_lots_product FOREIGN KEY (product_id) REFERENCES products(id),
    CONSTRAINT fk_lots_receipt_item FOREIGN KEY (inbound_receipt_item_id) REFERENCES inbound_receipt_items(id),
    CONSTRAINT chk_lots_quantities CHECK (quantity_on_hand >= allocated_quantity AND allocated_quantity >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inbound_receipt_item_lots (
    id BIGINT NOT NULL AUTO_INCREMENT,
    receipt_item_id BIGINT NOT NULL,
    lot_code VARCHAR(80) NULL,
    manufactured_at DATE NULL,
    expiry_date DATE NULL,
    expected_quantity DECIMAL(12,3) NOT NULL DEFAULT 0,
    actual_quantity DECIMAL(12,3) NULL,
    damaged_quantity DECIMAL(12,3) NOT NULL DEFAULT 0,
    location_code VARCHAR(50) NULL,
    note VARCHAR(1000) NULL,
    PRIMARY KEY (id), KEY ix_receipt_item_lots_item (receipt_item_id),
    CONSTRAINT fk_receipt_item_lots_item FOREIGN KEY (receipt_item_id) REFERENCES inbound_receipt_items(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE outbound_order_item_lot_allocations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    outbound_order_item_id BIGINT NOT NULL,
    inventory_lot_id BIGINT NOT NULL,
    allocated_quantity DECIMAL(12,3) NOT NULL DEFAULT 0,
    picked_quantity DECIMAL(12,3) NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id), UNIQUE KEY uk_outbound_lot_allocation (outbound_order_item_id, inventory_lot_id),
    CONSTRAINT fk_outbound_lot_item FOREIGN KEY (outbound_order_item_id) REFERENCES outbound_order_items(id),
    CONSTRAINT fk_outbound_lot_lot FOREIGN KEY (inventory_lot_id) REFERENCES inventory_lots(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inbound_receipt_drafts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    created_by BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT',
    payload_json JSON NOT NULL,
    submitted_receipt_id BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id), KEY ix_inbound_drafts_owner (created_by, status), KEY ix_inbound_drafts_customer (customer_id, status),
    CONSTRAINT fk_inbound_drafts_user FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT fk_inbound_drafts_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_inbound_drafts_receipt FOREIGN KEY (submitted_receipt_id) REFERENCES inbound_receipts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE inbound_item_attachments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    receipt_item_id BIGINT NOT NULL,
    original_file_name VARCHAR(255) NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    caption VARCHAR(500) NULL,
    uploaded_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at DATETIME NULL,
    PRIMARY KEY (id), KEY ix_inbound_attachments_item (receipt_item_id, created_at),
    CONSTRAINT fk_inbound_attachments_item FOREIGN KEY (receipt_item_id) REFERENCES inbound_receipt_items(id),
    CONSTRAINT fk_inbound_attachments_user FOREIGN KEY (uploaded_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE service_tariffs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    service_type VARCHAR(40) NOT NULL,
    service_package VARCHAR(20) NULL,
    unit VARCHAR(30) NOT NULL,
    unit_price DECIMAL(15,2) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'INACTIVE',
    created_by BIGINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id), UNIQUE KEY uk_service_tariffs_code (code),
    KEY ix_tariffs_lookup (service_type, status, effective_from, effective_to),
    CONSTRAINT fk_tariffs_created_by FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT chk_tariff_price CHECK (unit_price >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE invoice_items
    ADD COLUMN tariff_id BIGINT NULL,
    ADD COLUMN tariff_code_snapshot VARCHAR(50) NULL,
    ADD COLUMN tariff_name_snapshot VARCHAR(150) NULL,
    ADD COLUMN price_override_reason VARCHAR(500) NULL,
    ADD COLUMN price_override_by BIGINT NULL,
    ADD KEY ix_invoice_items_tariff (tariff_id),
    ADD CONSTRAINT fk_invoice_items_tariff FOREIGN KEY (tariff_id) REFERENCES service_tariffs(id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_invoice_items_price_override_by FOREIGN KEY (price_override_by) REFERENCES users(id);

CREATE TABLE customer_contracts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    contract_code VARCHAR(50) NOT NULL,
    previous_contract_id BIGINT NULL,
    service_package VARCHAR(20) NOT NULL,
    capacity_m3 DECIMAL(12,2) NOT NULL,
    tariff_id BIGINT NULL,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    signed_at DATETIME NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    note VARCHAR(1000) NULL,
    PRIMARY KEY (id), UNIQUE KEY uk_customer_contract_code (contract_code),
    KEY ix_contract_customer_status_end (customer_id, status, end_date),
    CONSTRAINT fk_contract_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_contract_previous FOREIGN KEY (previous_contract_id) REFERENCES customer_contracts(id),
    CONSTRAINT fk_contract_tariff FOREIGN KEY (tariff_id) REFERENCES service_tariffs(id),
    CONSTRAINT fk_contract_created_by FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE customer_authorized_contacts (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    title VARCHAR(100) NULL,
    permission_type VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id), KEY ix_authorized_contacts_customer (customer_id, status),
    CONSTRAINT fk_authorized_contacts_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_authorized_contacts_user FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE user_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recipient_user_id BIGINT NOT NULL,
    notification_type VARCHAR(50) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body VARCHAR(1000) NOT NULL,
    reference_type VARCHAR(40) NULL,
    reference_id BIGINT NULL,
    read_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at DATETIME NULL,
    PRIMARY KEY (id), KEY ix_notifications_user_read_created (recipient_user_id, read_at, created_at),
    CONSTRAINT fk_notifications_recipient FOREIGN KEY (recipient_user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE payment_callback_events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    payment_id BIGINT NULL,
    provider VARCHAR(30) NOT NULL,
    callback_type VARCHAR(30) NOT NULL,
    txn_ref VARCHAR(100) NOT NULL,
    response_code VARCHAR(30) NULL,
    signature_valid BOOLEAN NOT NULL,
    amount_valid BOOLEAN NULL,
    processing_result VARCHAR(40) NOT NULL,
    received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    safe_payload JSON NULL,
    PRIMARY KEY (id), KEY ix_callback_txn_received (txn_ref, received_at), KEY ix_callback_result_time (processing_result, received_at),
    CONSTRAINT fk_callback_payment FOREIGN KEY (payment_id) REFERENCES payments(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE outbound_shortage_reports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    order_item_id BIGINT NOT NULL,
    reported_quantity DECIMAL(12,3) NOT NULL,
    reason_code VARCHAR(40) NOT NULL,
    note VARCHAR(1000) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    reported_by BIGINT NOT NULL,
    resolved_by BIGINT NULL,
    resolved_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id), KEY ix_shortage_order_status (order_id, status),
    CONSTRAINT fk_shortage_order FOREIGN KEY (order_id) REFERENCES outbound_orders(id),
    CONSTRAINT fk_shortage_order_item FOREIGN KEY (order_item_id) REFERENCES outbound_order_items(id),
    CONSTRAINT fk_shortage_reported_by FOREIGN KEY (reported_by) REFERENCES users(id),
    CONSTRAINT fk_shortage_resolved_by FOREIGN KEY (resolved_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE auth_refresh_tokens (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    token_hash CHAR(64) NOT NULL,
    family_id CHAR(36) NOT NULL,
    expires_at DATETIME NOT NULL,
    revoked_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id), UNIQUE KEY uk_refresh_token_hash (token_hash),
    KEY ix_refresh_user_expiry (user_id, expires_at), KEY ix_refresh_family (family_id),
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Safe sample configuration. Activate/edit these rows explicitly in Admin before billing/stock operations.
INSERT IGNORE INTO warehouse_zones (zone_code, name, capacity_m3, storage_condition, status)
VALUES ('A', 'Khu thường (mẫu)', 100.000, 'Nhiệt độ thường', 'INACTIVE'),
       ('B', 'Khu mát (mẫu)', 25.000, '2–8°C', 'INACTIVE'),
       ('C', 'Khu hàng dễ vỡ (mẫu)', 20.000, 'Tránh rung lắc', 'INACTIVE');

INSERT IGNORE INTO service_tariffs (code, name, service_type, service_package, unit, unit_price, effective_from, status)
VALUES ('DEMO-STORAGE-M3-DAY', 'Phí lưu kho mẫu', 'STORAGE', NULL, 'm3/ngày', 10000.00, '2026-01-01', 'INACTIVE'),
       ('DEMO-INBOUND-UNIT', 'Phí xử lý nhập mẫu', 'INBOUND', NULL, 'đơn vị', 1000.00, '2026-01-01', 'INACTIVE'),
       ('DEMO-OUTBOUND-UNIT', 'Phí xử lý xuất mẫu', 'OUTBOUND', NULL, 'đơn vị', 1500.00, '2026-01-01', 'INACTIVE');
