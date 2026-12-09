-- Apply ONCE to an existing database before deploying the new backend. Back up first.
-- Historical invoices, prices and existing customer/contract capacities are NOT rewritten.
CREATE TABLE warehouse_capacity_lock (id INT PRIMARY KEY) ENGINE=InnoDB;
INSERT INTO warehouse_capacity_lock(id) VALUES(1);

ALTER TABLE customer_contracts
  ADD COLUMN billing_mode VARCHAR(20) NOT NULL DEFAULT 'LEGACY',
  ADD COLUMN rental_monthly_fee DECIMAL(15,2) NULL,
  ADD COLUMN rental_vat_rate DECIMAL(5,2) NULL,
  ADD COLUMN reservation_expires_at DATETIME NULL,
  ADD COLUMN activated_at DATETIME NULL;
ALTER TABLE invoices
  ADD COLUMN rental_contract_id BIGINT NULL,
  ADD COLUMN rental_period_index INT NULL,
  ADD KEY ix_invoice_rental_period(rental_contract_id,rental_period_index),
  ADD CONSTRAINT fk_invoice_rental_contract FOREIGN KEY(rental_contract_id) REFERENCES customer_contracts(id);

-- Stop instead of silently shrinking an occupied zone or removing extra live zones.
DELIMITER $$
CREATE PROCEDURE configure_fixed_rental_zones()
BEGIN
  IF EXISTS(SELECT 1 FROM warehouse_zones WHERE zone_code NOT IN ('A','B','C')) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Review extra warehouse zones before migration';
  END IF;
  IF EXISTS(SELECT i.zone_id FROM inventory i JOIN products p ON p.id=i.product_id
      GROUP BY i.zone_id HAVING SUM(i.quantity*p.volume_m3)>2000) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='Existing stock exceeds fixed zone capacity';
  END IF;
  INSERT IGNORE INTO warehouse_zones(zone_code,name,capacity_m3,storage_condition,status)
  VALUES ('A','Kho SGU - Khu thuong',2000,'Kho rao','ACTIVE'),
         ('B','Kho SGU - Khu dien tu',2000,'Kho rao','ACTIVE'),
         ('C','Kho SGU - Khu mat',2000,'Khu mat','ACTIVE');
  UPDATE warehouse_zones SET capacity_m3=2000,status='ACTIVE' WHERE zone_code IN ('A','B','C');
END$$
DELIMITER ;
CALL configure_fixed_rental_zones();
DROP PROCEDURE configure_fixed_rental_zones;

-- New public package prices. Existing invoice lines retain their stored snapshots.
UPDATE service_tariffs SET status='INACTIVE' WHERE service_type IN ('INBOUND','OUTBOUND');
INSERT INTO service_tariffs(code,name,service_type,service_package,unit,unit_price,effective_from,status)
VALUES ('RENT-STANDARD-100','Thue kho STANDARD 100 m3','STORAGE','STANDARD','tháng',5000000,'2026-01-01','ACTIVE'),
       ('RENT-PRO-500','Thue kho PRO 500 m3','STORAGE','PRO','tháng',25000000,'2026-01-01','ACTIVE'),
       ('RENT-ENTERPRISE-1000','Thue kho ENTERPRISE 1000 m3','STORAGE','ENTERPRISE','tháng',50000000,'2026-01-01','ACTIVE');
