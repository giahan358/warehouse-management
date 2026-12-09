-- Full database snapshot, including every migration through 20261208_02.
-- Demo data completed on 2026-12-04. Import into an empty/disposable database only.
-- Demo EMAIL accounts use SguDemo@2026; replace these accounts before public use.
-- For a NEW or DISPOSABLE database: this script resets tables and sample data.
-- Run this file alone; do not reapply the bundled migrations after importing it.
-- Existing databases: apply only pending files in docs/migrations in filename order.
-- Keep the original migration files for upgrading existing installations.
-- =====================================================================
--  QUY ƯỚC NGHIỆP VỤ (xử lý ở Service, dùng @Transactional):
--   - Tồn khả dụng = quantity - allocated_quantity
--   - Khách tạo đơn xuất (PENDING)        : allocated_quantity += qty
--   - Nhân viên bắt đầu soạn (PREPARING)  : quantity -= qty, allocated_quantity -= qty
--   - Hủy đơn khi PENDING                 : allocated_quantity -= qty
--   - Xác nhận nhập kho (CONFIRMED)       : quantity += actual_quantity (hàng hỏng không cộng)
--   - Khách chỉ sửa/hủy phiếu nhập khi SCHEDULED, hủy đơn xuất khi PENDING
--   - COD chỉ ADMIN được xác nhận
--   - Mọi API của CUSTOMER phải lọc theo customer_id của user đăng nhập
-- =====================================================================

CREATE DATABASE IF NOT EXISTS warehouse_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE warehouse_db;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS users;
DROP TABLE IF EXISTS customers;
DROP TABLE IF EXISTS customer_plan_change_requests;
DROP TABLE IF EXISTS products;
DROP TABLE IF EXISTS inventory;
DROP TABLE IF EXISTS inbound_receipts;
DROP TABLE IF EXISTS inbound_receipt_items;
DROP TABLE IF EXISTS outbound_orders;
DROP TABLE IF EXISTS outbound_order_items;
DROP TABLE IF EXISTS invoices;
DROP TABLE IF EXISTS invoice_items;
DROP TABLE IF EXISTS payments;
DROP TABLE IF EXISTS email_notifications;
DROP TABLE IF EXISTS warehouse_zones;
DROP TABLE IF EXISTS warehouse_zone_categories;
DROP TABLE IF EXISTS inventory_movements;
DROP TABLE IF EXISTS inventory_audits;
DROP TABLE IF EXISTS inventory_audit_items;
DROP TABLE IF EXISTS inventory_lots;
DROP TABLE IF EXISTS inbound_receipt_item_lots;
DROP TABLE IF EXISTS outbound_order_item_lot_allocations;
DROP TABLE IF EXISTS inbound_receipt_drafts;
DROP TABLE IF EXISTS inbound_item_attachments;
DROP TABLE IF EXISTS service_tariffs;
DROP TABLE IF EXISTS customer_contracts;
DROP TABLE IF EXISTS customer_authorized_contacts;
DROP TABLE IF EXISTS user_notifications;
DROP TABLE IF EXISTS payment_callback_events;
DROP TABLE IF EXISTS outbound_shortage_reports;
DROP TABLE IF EXISTS auth_refresh_tokens;
DROP TABLE IF EXISTS transport_vehicles;
DROP TABLE IF EXISTS warehouse_locations;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- 1. USERS (Google OAuth2, 3 vai trò, khóa/mở khóa, phương thức đăng nhập)
-- ---------------------------------------------------------------------
CREATE TABLE `users` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `full_name` varchar(150) NOT NULL,
  `email` varchar(255) UNIQUE NOT NULL,
  `phone` varchar(20),
  `password_hash` varchar(255),
  `google_id` varchar(255) UNIQUE,
  `login_method` varchar(20) NOT NULL DEFAULT 'EMAIL' COMMENT 'EMAIL hoặc GOOGLE',
  `role` varchar(30) NOT NULL COMMENT 'ADMIN, WAREHOUSE_STAFF, CUSTOMER',
  `status` varchar(20) NOT NULL COMMENT 'ACTIVE, LOCKED',
  `lock_reason` varchar(255) COMMENT 'Lý do khóa (nợ cước quá hạn...)',
  `created_at` datetime NOT NULL
);

-- ---------------------------------------------------------------------
-- 2. CUSTOMERS (hồ sơ doanh nghiệp + hạn mức m3 + tài khoản nhận COD)
-- ---------------------------------------------------------------------
CREATE TABLE `customers` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `user_id` bigint UNIQUE NOT NULL,
  `customer_code` varchar(30) UNIQUE NOT NULL COMMENT 'CUST-VN01',
  `business_name` varchar(200) NOT NULL,
  `tax_code` varchar(20) COMMENT 'Mã số thuế',
  `legal_representative` varchar(150),
  `phone` varchar(20) NOT NULL,
  `address` varchar(500) NOT NULL COMMENT 'Địa chỉ chung của doanh nghiệp',
  `billing_email` varchar(255) COMMENT 'Email nhận hóa đơn',
  `service_package` varchar(20) NOT NULL DEFAULT 'STANDARD' COMMENT 'STANDARD, PRO, ENTERPRISE',
  `capacity_m3` decimal(12,2) NOT NULL DEFAULT 0 COMMENT 'Hạn mức dung tích thuê',
  `bank_name` varchar(100) COMMENT 'Tài khoản nhận tiền COD',
  `bank_account_number` varchar(30),
  `bank_account_holder` varchar(150),
  `created_at` datetime NOT NULL
);

-- ---------------------------------------------------------------------
-- 3. PRODUCTS (sản phẩm thuộc sở hữu khách hàng)
-- ---------------------------------------------------------------------
CREATE TABLE `products` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `customer_id` bigint NOT NULL,
  `sku` varchar(100) NOT NULL,
  `barcode` varchar(50),
  `name` varchar(200) NOT NULL,
  `category` varchar(30) COMMENT 'ELECTRONIC, COSMETIC, PHARMA, FASHION, PACKAGING, OTHER',
  `description` text,
  `unit` varchar(30) NOT NULL,
  `length_cm` decimal(8,2),
  `width_cm` decimal(8,2),
  `height_cm` decimal(8,2),
  `volume_m3` decimal(12,6) COMMENT 'Thể tích 1 đơn vị (tính phí chiếm chỗ)',
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, HIDDEN',
  `created_at` datetime NOT NULL
);

-- ---------------------------------------------------------------------
-- 4. INVENTORY (tồn thực tế + tạm giữ + vị trí kệ)
-- ---------------------------------------------------------------------
CREATE TABLE `inventory` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `customer_id` bigint NOT NULL,
  `product_id` bigint NOT NULL,
  `quantity` decimal(12,3) NOT NULL DEFAULT 0 COMMENT 'Tồn thực tế (on-hand)',
  `allocated_quantity` decimal(12,3) NOT NULL DEFAULT 0 COMMENT 'Tạm giữ cho đơn xuất PENDING',
  `location_code` varchar(50) COMMENT 'Vị trí bin/rack, vd ZA-R04-S02-B12',
  `expiry_date` date COMMENT 'Hạn sử dụng (nếu có)',
  `updated_at` datetime NOT NULL,
  CONSTRAINT `chk_inventory_qty` CHECK (`quantity` >= 0 AND `allocated_quantity` >= 0 AND `allocated_quantity` <= `quantity`)
);

-- ---------------------------------------------------------------------
-- 5. INBOUND_RECEIPTS (phiếu hẹn nhập kho / ASN)
-- ---------------------------------------------------------------------
CREATE TABLE `inbound_receipts` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `receipt_code` varchar(50) UNIQUE NOT NULL,
  `customer_id` bigint NOT NULL,
  `created_by` bigint NOT NULL COMMENT 'User tạo phiếu (khách hàng)',
  `confirmed_by` bigint COMMENT 'Nhân viên xác nhận nhập kho',
  `status` varchar(30) NOT NULL COMMENT 'SCHEDULED, RECEIVING, CONFIRMED, CANCELLED',
  `vehicle_plate` varchar(20) COMMENT 'Biển số xe',
  `dock_code` varchar(20) COMMENT 'Cửa dock tiếp nhận, vd D-02',
  `time_slot` varchar(20) COMMENT 'Ca giao xe: MORNING hoặc AFTERNOON',
  `expected_at` datetime NOT NULL,
  `received_at` datetime,
  `note` text,
  `created_at` datetime NOT NULL
);

-- ---------------------------------------------------------------------
-- 6. INBOUND_RECEIPT_ITEMS
-- ---------------------------------------------------------------------
CREATE TABLE `inbound_receipt_items` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `receipt_id` bigint NOT NULL,
  `product_id` bigint NOT NULL,
  `expected_quantity` decimal(12,3) NOT NULL COMMENT 'Khai báo',
  `actual_quantity` decimal(12,3) COMMENT 'Thực nhận đạt, được cộng vào tồn',
  `damaged_quantity` decimal(12,3) NOT NULL DEFAULT 0 COMMENT 'Hư hỏng, không cộng tồn',
  `location_code` varchar(50) COMMENT 'Vị trí kệ gán khi kiểm đếm',
  `note` text
);

-- ---------------------------------------------------------------------
-- 7. OUTBOUND_ORDERS (đơn xuất kho + vận chuyển + COD)
-- ---------------------------------------------------------------------
CREATE TABLE `outbound_orders` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `order_code` varchar(50) UNIQUE NOT NULL,
  `customer_id` bigint NOT NULL,
  `created_by` bigint NOT NULL COMMENT 'User tạo đơn (khách hàng)',
  `recipient_name` varchar(150) NOT NULL,
  `recipient_phone` varchar(20) NOT NULL,
  `delivery_address` varchar(500) DEFAULT NULL,
  `carrier` varchar(30) COMMENT 'GHN, VIETTEL_POST, SELF_PICKUP',
  `tracking_code` varchar(50) COMMENT 'Mã vận đơn',
  `note` varchar(200),
  `status` varchar(30) NOT NULL COMMENT 'PENDING, PREPARING, PACKED, IN_DELIVERY, DELIVERED, RETURNED, CANCELLED',
  `payment_method` varchar(20) DEFAULT NULL COMMENT 'COD, NO_COLLECTION (no collection of goods payment)',
  `cod_amount` decimal(15,2) NOT NULL DEFAULT 0 COMMENT 'Tiền thu hộ',
  `cod_status` varchar(25) NOT NULL DEFAULT 'NONE' COMMENT 'NONE, PENDING_RECONCILE, COLLECTED, CONFIRMED, RETURNED',
  `cod_confirmed_by` bigint COMMENT 'Chỉ ADMIN',
  `cod_confirmed_at` datetime,
  `created_at` datetime NOT NULL
);

-- ---------------------------------------------------------------------
-- 8. OUTBOUND_ORDER_ITEMS
-- ---------------------------------------------------------------------
CREATE TABLE `outbound_order_items` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `order_id` bigint NOT NULL,
  `product_id` bigint NOT NULL,
  `quantity_requested` decimal(12,3) NOT NULL,
  `quantity_actual` decimal(12,3),
  `unit_price` decimal(15,2) NOT NULL COMMENT 'Phí dịch vụ kho trên mỗi đơn vị'
);

-- ---------------------------------------------------------------------
-- 9. INVOICES (hóa đơn phí dịch vụ kho)
-- ---------------------------------------------------------------------
CREATE TABLE `invoices` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `invoice_code` varchar(50) UNIQUE NOT NULL,
  `customer_id` bigint NOT NULL,
  `outbound_order_id` bigint COMMENT 'NULL nếu là hóa đơn phí lưu kho theo kỳ',
  `description` varchar(255) NOT NULL,
  `period_start` date,
  `period_end` date,
  `due_date` date,
  `amount` decimal(15,2) NOT NULL COMMENT 'Tiền dịch vụ trước thuế',
  `vat_rate` decimal(5,2) NOT NULL DEFAULT 0,
  `vat_amount` decimal(15,2) NOT NULL DEFAULT 0,
  `total_amount` decimal(15,2) NOT NULL,
  `status` varchar(20) NOT NULL COMMENT 'UNPAID, PAID, OVERDUE, CANCELLED',
  `created_at` datetime NOT NULL,
  CONSTRAINT `chk_invoice_total` CHECK (`total_amount` = `amount` + `vat_amount`)
);

-- ---------------------------------------------------------------------
-- 10. INVOICE_ITEMS (các khoản mục phí trong hóa đơn)
-- ---------------------------------------------------------------------
CREATE TABLE `invoice_items` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `invoice_id` bigint NOT NULL,
  `description` varchar(255) NOT NULL COMMENT 'Phí lưu kho, nâng hạ Inbound, đóng gói Outbound...',
  `quantity` decimal(15,3) NOT NULL,
  `unit` varchar(30) NOT NULL,
  `unit_price` decimal(15,2) NOT NULL,
  `line_amount` decimal(15,2) NOT NULL
);

-- ---------------------------------------------------------------------
-- 11. PAYMENTS (VNPay Sandbox + COD)
-- ---------------------------------------------------------------------
CREATE TABLE `payments` (
  `id` bigint PRIMARY KEY AUTO_INCREMENT,
  `invoice_id` bigint NOT NULL,
  `payment_method` varchar(20) NOT NULL COMMENT 'VNPAY, COD',
  `transaction_ref` varchar(150),
  `amount` decimal(15,2) NOT NULL,
  `status` varchar(20) NOT NULL COMMENT 'PENDING, SUCCESS, FAILED',
  `vnp_txn_ref` varchar(100) UNIQUE COMMENT 'vnp_TxnRef gửi sang VNPay',
  `vnp_transaction_no` varchar(50),
  `vnp_bank_code` varchar(20),
  `vnp_response_code` varchar(5) COMMENT '00 = thành công, 24 = khách hủy',
  `confirmed_by` bigint COMMENT 'Admin xác nhận COD',
  `paid_at` datetime
);

-- ---------------------------------------------------------------------
-- 12. EMAIL_NOTIFICATIONS
-- ---------------------------------------------------------------------
CREATE TABLE `email_notifications` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `customer_id` BIGINT NOT NULL,
  `outbound_order_id` BIGINT,
  `sent_by` BIGINT,
  `recipient_email` VARCHAR(255) NOT NULL,
  `subject` VARCHAR(255) NOT NULL,
  `content` TEXT NOT NULL,
  `status` VARCHAR(20) NOT NULL COMMENT 'PENDING, SENT, FAILED',
  `error_message` TEXT,
  `sent_at` DATETIME,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT `fk_email_notifications_customer` FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`),
  CONSTRAINT `fk_email_notifications_order` FOREIGN KEY (`outbound_order_id`) REFERENCES `outbound_orders` (`id`),
  CONSTRAINT `fk_email_notifications_sender` FOREIGN KEY (`sent_by`) REFERENCES `users` (`id`)
);

-- =====================================================================
-- DỮ LIỆU MẪU
-- =====================================================================

INSERT INTO `users` (`id`, `full_name`, `email`, `phone`, `password_hash`, `google_id`, `login_method`, `role`, `status`, `lock_reason`, `created_at`) VALUES
(1, 'Admin', 'admin@example.com', '0901000001', NULL, NULL, 'EMAIL', 'ADMIN', 'ACTIVE', NULL, '2026-10-19 13:51:42'),
(2, 'Nhân viên kho', 'staff@example.com', '0901000002', NULL, NULL, 'EMAIL', 'WAREHOUSE_STAFF', 'ACTIVE', NULL, '2026-10-19 13:51:42'),
(3, 'Khách hàng An', 'an@example.com', '0901000003', NULL, 'google-id-an-123', 'GOOGLE', 'CUSTOMER', 'ACTIVE', NULL, '2026-10-19 13:51:42'),
(4, 'Khách hàng Bình', 'binh@example.com', '0901000004', NULL, NULL, 'EMAIL', 'CUSTOMER', 'ACTIVE', NULL, '2026-10-19 13:51:42'),
(5, 'Khách hàng Cường', 'cuong@example.com', '0901000005', NULL, 'google-id-cuong-456', 'GOOGLE', 'CUSTOMER', 'LOCKED', 'Nợ cước phí kho quá hạn', '2026-10-19 13:51:42');

INSERT INTO `customers` (`id`, `user_id`, `customer_code`, `business_name`, `tax_code`, `legal_representative`, `phone`, `address`, `billing_email`, `service_package`, `capacity_m3`, `bank_name`, `bank_account_number`, `bank_account_holder`, `created_at`) VALUES
(1, 3, 'CUST-VN01', 'Cửa hàng An Phát', '0314892019', 'Nguyễn Văn An', '0902000001', 'Quận 1, TP Hồ Chí Minh', 'ketoan@anphat.vn', 'ENTERPRISE', 3200.00, 'Vietcombank', '0071000123456', 'CUA HANG AN PHAT', '2026-10-19 13:51:42'),
(2, 4, 'CUST-VN02', 'Cửa hàng Bình Minh', '0108933211', 'Trần Bình', '0902000002', 'Quận 7, TP Hồ Chí Minh', 'ketoan@binhminh.vn', 'PRO', 650.00, 'Techcombank', '19031234567890', 'CUA HANG BINH MINH', '2026-10-19 13:51:42'),
(3, 5, 'CUST-VN03', 'Dược phẩm Trung Đô', '0300188732', 'Phạm Văn Cường', '0902000003', 'Gò Vấp, TP Hồ Chí Minh', 'ketoan@trungdo.vn', 'PRO', 450.00, NULL, NULL, NULL, '2026-10-19 13:51:42');

INSERT INTO `products` (`id`, `customer_id`, `sku`, `barcode`, `name`, `category`, `description`, `unit`, `length_cm`, `width_cm`, `height_cm`, `volume_m3`, `status`, `created_at`) VALUES
(1, 1, 'AN-SP001', '8935002148101', 'Thùng giấy', 'PACKAGING', 'Thùng giấy đóng gói', 'thùng', 50, 40, 30, 0.060000, 'ACTIVE', '2026-10-19 13:51:42'),
(2, 1, 'AN-SP002', '8935002148102', 'Hộp carton', 'PACKAGING', 'Hộp carton kích thước vừa', 'hộp', 30, 20, 15, 0.009000, 'ACTIVE', '2026-10-19 13:51:42'),
(3, 2, 'BM-SP001', '8935002148201', 'Chai nhựa', 'OTHER', 'Chai nhựa dung tích 500ml', 'thùng', 40, 30, 25, 0.030000, 'ACTIVE', '2026-10-19 13:51:42'),
(4, 2, 'BM-SP002', '8935002148202', 'Túi đóng gói', 'PACKAGING', 'Túi đóng gói hàng hóa', 'gói', 25, 20, 10, 0.005000, 'ACTIVE', '2026-10-19 13:51:42'),
(5, 1, 'SKU-TG-4402', '8935002148301', 'Router Wi-Fi 6 Mesh Enterprise AX3000', 'ELECTRONIC', 'Băng tần kép, 4 anten rời', 'hộp', 26, 18.5, 6.5, 0.003127, 'ACTIVE', '2026-10-19 13:51:42');

INSERT INTO `inventory` (`id`, `customer_id`, `product_id`, `quantity`, `allocated_quantity`, `location_code`, `expiry_date`, `updated_at`) VALUES
(1, 1, 1, 90.000, 0.000, 'ZA-R04-S01-B08', NULL, '2026-10-19 13:51:42'),
(2, 1, 2, 230.000, 0.000, 'ZA-R04-S02-B12', NULL, '2026-10-19 13:51:42'),
(3, 2, 3, 80.000, 5.000, 'ZA-R05-S01-B01', NULL, '2026-10-19 13:51:42'),
(4, 2, 4, 150.000, 0.000, 'ZA-R05-S01-B02', NULL, '2026-10-19 13:51:42'),
(5, 1, 5, 260.000, 0.000, 'ZB-E01-S01-B04', NULL, '2026-10-19 13:51:42');

INSERT INTO `inbound_receipts` (`id`, `receipt_code`, `customer_id`, `created_by`, `confirmed_by`, `status`, `vehicle_plate`, `dock_code`, `time_slot`, `expected_at`, `received_at`, `note`, `created_at`) VALUES
(1, 'NK-202610-0001', 1, 3, 2, 'CONFIRMED', '51D-894.22', 'A-03', 'MORNING', '2026-10-14 13:51:42', '2026-10-14 13:51:42', 'Đã nhận đủ hàng', '2026-10-13 13:51:42'),
(2, 'NK-202610-0002', 2, 4, NULL, 'SCHEDULED', '29C-774.19', NULL, 'AFTERNOON', '2026-10-21 13:51:42', NULL, 'Chờ khách gửi hàng đến', '2026-10-19 13:51:42'),
(3, 'NK-202610-0003', 1, 3, NULL, 'RECEIVING', '51D-892.44', 'D-04', 'MORNING', '2026-10-19 10:30:00', NULL, 'Đang kiểm đếm tại dock', '2026-10-18 14:15:00');

INSERT INTO `inbound_receipt_items` (`id`, `receipt_id`, `product_id`, `expected_quantity`, `actual_quantity`, `damaged_quantity`, `location_code`, `note`) VALUES
(1, 1, 1, 100.000, 100.000, 0, 'ZA-R04-S01-B08', 'Đã kiểm đếm'),
(2, 1, 2, 250.000, 250.000, 0, 'ZA-R04-S02-B12', 'Đã kiểm đếm'),
(3, 2, 3, 80.000, NULL, 0, NULL, 'Chưa nhận hàng'),
(4, 3, 5, 200.000, 196.000, 4.000, 'ZB-E01-S01-B04', '4 hộp móp bao bì, lập biên bản');

INSERT INTO `outbound_orders` (`id`, `order_code`, `customer_id`, `created_by`, `recipient_name`, `recipient_phone`, `delivery_address`, `carrier`, `tracking_code`, `note`, `status`, `payment_method`, `cod_amount`, `cod_status`, `cod_confirmed_by`, `cod_confirmed_at`, `created_at`) VALUES
(1, 'OUT-2026-0001', 1, 3, 'Nguyễn Văn Nam', '0913000001', 'Quận 3, TP Hồ Chí Minh', 'GHN', 'GHN-8912401', NULL, 'DELIVERED', 'COD', 4850000.00, 'CONFIRMED', 1, '2026-10-19 13:30:00', '2026-10-16 13:51:42'),
(2, 'OUT-2026-0002', 2, 4, 'Trần Thị Mai', '0913000002', 'Thủ Đức, TP Hồ Chí Minh', 'VIETTEL_POST', NULL, NULL, 'PENDING', 'NO_COLLECTION', 0.00, 'NONE', NULL, NULL, '2026-10-19 13:51:42');

INSERT INTO `outbound_order_items` (`id`, `order_id`, `product_id`, `quantity_requested`, `quantity_actual`, `unit_price`) VALUES
(1, 1, 1, 10.000, 10.000, 5000.00),
(2, 1, 2, 20.000, 20.000, 3000.00),
(3, 2, 3, 5.000, NULL, 7000.00);

INSERT INTO `invoices` (`id`, `invoice_code`, `customer_id`, `outbound_order_id`, `description`, `period_start`, `period_end`, `due_date`, `amount`, `vat_rate`, `vat_amount`, `total_amount`, `status`, `created_at`) VALUES
(1, 'INV-202610-0001', 1, 1, 'Phí dịch vụ xuất kho', '2026-10-16', '2026-10-16', '2026-10-30', 110000.00, 0, 0, 110000.00, 'PAID', '2026-10-16 13:51:42'),
(2, 'INV-202610-0002', 2, 2, 'Phí dịch vụ xuất kho', '2026-10-19', '2026-10-19', '2026-11-02', 35000.00, 0, 0, 35000.00, 'UNPAID', '2026-10-19 13:51:42'),
(3, 'INV-202610-AP01', 1, NULL, 'Phí dịch vụ kho tháng 10/2026', '2026-10-01', '2026-10-31', '2026-10-30', 38500000.00, 0, 0, 38500000.00, 'UNPAID', '2026-10-20 08:00:00'),
(4, 'INV-202609-TD04', 3, NULL, 'Phí dịch vụ kho tháng 09/2026', '2026-09-01', '2026-09-30', '2026-10-10', 38500000.00, 8.00, 3080000.00, 41580000.00, 'OVERDUE', '2026-09-20 08:00:00');

INSERT INTO `invoice_items` (`id`, `invoice_id`, `description`, `quantity`, `unit`, `unit_price`, `line_amount`) VALUES
(1, 1, 'Phí xuất kho Thùng giấy', 10, 'thùng', 5000.00, 50000.00),
(2, 1, 'Phí xuất kho Hộp carton', 20, 'hộp', 3000.00, 60000.00),
(3, 2, 'Phí xuất kho Chai nhựa', 5, 'thùng', 7000.00, 35000.00),
(4, 3, 'Phí thuê diện tích lưu kho Zone B', 1000, 'm3', 27000.00, 27000000.00),
(5, 3, 'Phí lưu kho hàng lạnh Zone C', 150, 'm3', 18000.00, 2700000.00),
(6, 3, 'Phí nâng hạ & bốc dỡ Inbound', 6, 'chuyến', 600000.00, 3600000.00),
(7, 3, 'Phí đóng gói & in tem Outbound', 520, 'kiện', 10000.00, 5200000.00),
(8, 4, 'Phí lưu kho lạnh tháng 09/2026', 1, 'kỳ', 38500000.00, 38500000.00);

INSERT INTO `payments` (`id`, `invoice_id`, `payment_method`, `transaction_ref`, `amount`, `status`, `vnp_txn_ref`, `vnp_transaction_no`, `vnp_bank_code`, `vnp_response_code`, `confirmed_by`, `paid_at`) VALUES
(1, 1, 'COD', 'COD-DEMO-001', 110000.00, 'SUCCESS', NULL, NULL, NULL, NULL, 1, '2026-10-19 13:51:42'),
(2, 2, 'VNPAY', NULL, 35000.00, 'PENDING', 'INV-202610-0002-T1', NULL, NULL, NULL, NULL, NULL),
(3, 4, 'VNPAY', NULL, 41580000.00, 'FAILED', 'INV-202609-TD04', NULL, NULL, '24', NULL, NULL);

INSERT INTO `email_notifications` (`id`, `customer_id`, `outbound_order_id`, `sent_by`, `recipient_email`, `subject`, `content`, `status`, `error_message`, `sent_at`, `created_at`) VALUES
(1, 2, 2, 1, 'binh@example.com', 'Thông báo đơn xuất kho',
 'Xin chào Khách hàng Bình, đơn hàng OUT-2026-0002 đang được chuẩn bị.',
 'SENT', NULL, '2026-10-19 15:56:28', '2026-10-19 15:56:28');

-- =====================================================================
-- KHÓA NGOẠI & INDEX
-- =====================================================================
CREATE UNIQUE INDEX `products_index_0` ON `products` (`customer_id`, `sku`);
CREATE UNIQUE INDEX `inventory_index_1` ON `inventory` (`customer_id`, `product_id`);
CREATE INDEX `idx_inbound_status` ON `inbound_receipts` (`status`, `expected_at`);
CREATE INDEX `idx_outbound_status` ON `outbound_orders` (`status`, `created_at`);
CREATE INDEX `idx_invoice_customer_status` ON `invoices` (`customer_id`, `status`);

ALTER TABLE `customers` ADD CONSTRAINT `fk_customers_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`);
ALTER TABLE `products` ADD FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`);
ALTER TABLE `inventory` ADD FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`);
ALTER TABLE `inventory` ADD FOREIGN KEY (`product_id`) REFERENCES `products` (`id`);
ALTER TABLE `inbound_receipts` ADD FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`);
ALTER TABLE `inbound_receipts` ADD FOREIGN KEY (`created_by`) REFERENCES `users` (`id`);
ALTER TABLE `inbound_receipts` ADD FOREIGN KEY (`confirmed_by`) REFERENCES `users` (`id`);
ALTER TABLE `inbound_receipt_items` ADD FOREIGN KEY (`receipt_id`) REFERENCES `inbound_receipts` (`id`);
ALTER TABLE `inbound_receipt_items` ADD FOREIGN KEY (`product_id`) REFERENCES `products` (`id`);
ALTER TABLE `outbound_orders` ADD FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`);
ALTER TABLE `outbound_orders` ADD FOREIGN KEY (`created_by`) REFERENCES `users` (`id`);
ALTER TABLE `outbound_orders` ADD FOREIGN KEY (`cod_confirmed_by`) REFERENCES `users` (`id`);
ALTER TABLE `outbound_order_items` ADD FOREIGN KEY (`order_id`) REFERENCES `outbound_orders` (`id`);
ALTER TABLE `outbound_order_items` ADD FOREIGN KEY (`product_id`) REFERENCES `products` (`id`);
ALTER TABLE `invoices` ADD FOREIGN KEY (`customer_id`) REFERENCES `customers` (`id`);
ALTER TABLE `invoices` ADD FOREIGN KEY (`outbound_order_id`) REFERENCES `outbound_orders` (`id`);
ALTER TABLE `invoice_items` ADD FOREIGN KEY (`invoice_id`) REFERENCES `invoices` (`id`);
ALTER TABLE `payments` ADD FOREIGN KEY (`invoice_id`) REFERENCES `invoices` (`id`);
ALTER TABLE `payments` ADD FOREIGN KEY (`confirmed_by`) REFERENCES `users` (`id`);

-- =====================================================================
-- Bundled migration: 2026-11-04-account-setup-token.sql
-- =====================================================================
-- Idempotently adds account-setup fields and the Google ID uniqueness constraint.
-- The current warehouse_db.sql already contains these schema elements.

SET @has_password_setup_token_hash = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'password_setup_token_hash'
);
SET @migration_sql = IF(
    @has_password_setup_token_hash = 0,
    'ALTER TABLE users ADD COLUMN password_setup_token_hash varchar(64) NULL',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @has_password_setup_expires_at = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'password_setup_expires_at'
);
SET @migration_sql = IF(
    @has_password_setup_expires_at = 0,
    'ALTER TABLE users ADD COLUMN password_setup_expires_at datetime NULL',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @has_unique_google_id = (
    SELECT COUNT(*)
    FROM information_schema.statistics s
    WHERE s.table_schema = DATABASE()
      AND s.table_name = 'users'
      AND s.column_name = 'google_id'
      AND s.non_unique = 0
      AND (
          SELECT COUNT(*)
          FROM information_schema.statistics index_columns
          WHERE index_columns.table_schema = s.table_schema
            AND index_columns.table_name = s.table_name
            AND index_columns.index_name = s.index_name
      ) = 1
);
SET @migration_sql = IF(
    @has_unique_google_id = 0,
    'ALTER TABLE users ADD CONSTRAINT uq_users_google_id UNIQUE (google_id)',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

-- =====================================================================
-- Bundled migration: 2026-11-10-outbound-invoice-notes.sql
-- =====================================================================
-- Adds optional operational notes required by the outbound and invoice API contracts.
ALTER TABLE outbound_orders
    ADD COLUMN last_status_note VARCHAR(255) NULL COMMENT 'Lý do hủy/hoàn đơn gần nhất';

ALTER TABLE outbound_orders
    ADD COLUMN approved_by BIGINT NULL COMMENT 'Admin/Staff tiếp nhận đơn',
    ADD COLUMN approved_at DATETIME NULL;

ALTER TABLE outbound_orders
    ADD CONSTRAINT fk_outbound_approved_by FOREIGN KEY (approved_by) REFERENCES users (id);

ALTER TABLE outbound_order_items
    ADD COLUMN pick_note VARCHAR(255) NULL COMMENT 'Ghi chú khi soạn thiếu hàng';

ALTER TABLE invoices
    ADD COLUMN cancel_reason VARCHAR(255) NULL;

-- =====================================================================
-- Bundled migration: 2026-11-22-email-verification.sql
-- =====================================================================
-- Adds separate state for email ownership verification.
-- Existing accounts remain verified; new email registrations explicitly set false.

SET @has_email_verified = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'email_verified'
);
SET @migration_sql = IF(
    @has_email_verified = 0,
    'ALTER TABLE users ADD COLUMN email_verified boolean NOT NULL DEFAULT TRUE',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

UPDATE users SET email_verified = TRUE WHERE email_verified IS NULL;

SET @has_verification_token_hash = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'email_verification_token_hash'
);
SET @migration_sql = IF(
    @has_verification_token_hash = 0,
    'ALTER TABLE users ADD COLUMN email_verification_token_hash varchar(64) NULL',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @has_verification_expires_at = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'email_verification_expires_at'
);
SET @migration_sql = IF(
    @has_verification_expires_at = 0,
    'ALTER TABLE users ADD COLUMN email_verification_expires_at datetime NULL',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @has_verification_sent_at = (
    SELECT COUNT(*)
    FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND table_name = 'users'
      AND column_name = 'email_verification_sent_at'
);
SET @migration_sql = IF(
    @has_verification_sent_at = 0,
    'ALTER TABLE users ADD COLUMN email_verification_sent_at datetime NULL',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

SET @has_unique_verification_token_hash = (
    SELECT COUNT(*)
    FROM information_schema.statistics s
    WHERE s.table_schema = DATABASE()
      AND s.table_name = 'users'
      AND s.column_name = 'email_verification_token_hash'
      AND s.non_unique = 0
      AND (
          SELECT COUNT(*)
          FROM information_schema.statistics index_columns
          WHERE index_columns.table_schema = s.table_schema
            AND index_columns.table_name = s.table_name
            AND index_columns.index_name = s.index_name
      ) = 1
);
SET @migration_sql = IF(
    @has_unique_verification_token_hash = 0,
    'ALTER TABLE users ADD CONSTRAINT uq_users_email_verification_token_hash UNIQUE (email_verification_token_hash)',
    'SELECT 1'
);
PREPARE migration_statement FROM @migration_sql;
EXECUTE migration_statement;
DEALLOCATE PREPARE migration_statement;

-- =====================================================================
-- Bundled migration: 20261130_01__workflow_extensions_and_refresh_tokens.sql
-- =====================================================================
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

-- =====================================================================
-- Bundled migration: 20261130_02__transport_vehicles.sql
-- =====================================================================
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

-- =====================================================================
-- Bundled migration: 20261130_03__self_pickup_optional_fields.sql
-- =====================================================================
-- SELF_PICKUP orders do not require a delivery address; collection instructions are normalized below.
-- The Backend still validates that both fields are present for delivery carriers.
ALTER TABLE outbound_orders
    MODIFY COLUMN delivery_address VARCHAR(500) NULL,
    MODIFY COLUMN payment_method VARCHAR(20) NULL COMMENT 'COD, NO_COLLECTION (no collection of goods payment)';

-- =====================================================================
-- Bundled migration: 20261130_04__warehouse_locations.sql
-- =====================================================================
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

-- =====================================================================
-- Bundled migration: 20261203_01__monthly_service_plan_prices.sql
-- =====================================================================
-- Default monthly package prices: 50,000 VND per m3 of package capacity.
-- Apply to the existing database after the earlier migrations.
-- Re-running this migration does not duplicate or overwrite an existing tariff.
INSERT INTO service_tariffs
    (code, name, service_type, service_package, unit, unit_price, effective_from, status)
SELECT defaults.code, defaults.name, 'STORAGE', defaults.service_package, 'tháng',
       defaults.unit_price, '2026-12-03', 'ACTIVE'
FROM (
    SELECT 'PLAN-STANDARD-MONTH-50K' AS code, 'Thuê kho STANDARD (100 m³)' AS name,
           'STANDARD' AS service_package, 5000000.00 AS unit_price
    UNION ALL
    SELECT 'PLAN-PRO-MONTH-50K', 'Thuê kho PRO (500 m³)', 'PRO', 25000000.00
    UNION ALL
    SELECT 'PLAN-ENTERPRISE-MONTH-50K', 'Thuê kho ENTERPRISE (1.500 m³)', 'ENTERPRISE', 75000000.00
) AS defaults
WHERE NOT EXISTS (SELECT 1 FROM service_tariffs existing WHERE existing.code = defaults.code);

-- =====================================================================
-- Bundled migration: 20261203_02__customer_plan_change_requests.sql
-- =====================================================================
-- Customer-requested mid-contract plan upgrades (no general audit log).
CREATE TABLE IF NOT EXISTS customer_plan_change_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    requested_package VARCHAR(20) NOT NULL,
    previous_package VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    requested_by BIGINT NOT NULL,
    requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    effective_date DATE NULL,
    decided_by BIGINT NULL,
    decided_at DATETIME NULL,
    PRIMARY KEY (id),
    KEY ix_plan_change_status_date (status, effective_date),
    KEY ix_plan_change_customer_status (customer_id, status),
    CONSTRAINT fk_plan_change_customer FOREIGN KEY (customer_id) REFERENCES customers(id),
    CONSTRAINT fk_plan_change_requested_by FOREIGN KEY (requested_by) REFERENCES users(id),
    CONSTRAINT fk_plan_change_decided_by FOREIGN KEY (decided_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- =====================================================================
-- Snapshot-only demo data completion (not an upgrade migration).
-- =====================================================================
-- These statements configure only the sample data from THIS reset script.
-- Do not copy this section into an existing production database.
-- NULL remains intentional for pending events, absent tokens, no-expiry goods,
-- optional tariff overrides, removed bank/pallet fields, and open-ended tariffs.
START TRANSACTION;

-- The old fake Google IDs cannot be used with real Google OAuth. Demo accounts
-- use email/password instead; real Google accounts are created by the OAuth flow.
UPDATE users
SET password_hash = '$2a$10$yq0FpjoOsqrISZsF/WLCD.WHpBwWO5rPgOo6FaEIECUPRBZu1DZkG',
    google_id = NULL, login_method = 'EMAIL', email_verified = TRUE
WHERE id IN (1,2,3,4,5);

-- Fixed package capacities must match ServicePackage.defaultCapacityM3().
UPDATE customers c JOIN users u ON u.id = c.user_id
SET c.capacity_m3 = CASE c.service_package
        WHEN 'STANDARD' THEN 100 WHEN 'PRO' THEN 500 WHEN 'ENTERPRISE' THEN 1500 END,
    c.billing_email = u.email,
    c.bank_name = NULL, c.bank_account_number = NULL, c.bank_account_holder = NULL
WHERE c.id IN (1,2,3);

-- Working demo zones, including locations for inventory seeded above.
UPDATE warehouse_zones
SET name = CASE zone_code
        WHEN 'A' THEN 'Kho SGU - Khu thường'
        WHEN 'B' THEN 'Kho SGU - Khu điện tử'
        WHEN 'C' THEN 'Kho SGU - Khu mát' END,
    capacity_m3 = CASE zone_code WHEN 'C' THEN 500 ELSE 1000 END,
    storage_condition = CASE zone_code
        WHEN 'A' THEN 'Khô ráo, nhiệt độ thường'
        WHEN 'B' THEN 'Khô ráo, tránh ẩm và va đập'
        WHEN 'C' THEN 'Bảo quản mát 2–8°C' END,
    status = 'ACTIVE', created_by = 1, updated_by = 1
WHERE zone_code IN ('A','B','C');

INSERT INTO warehouse_zone_categories (zone_id,category)
SELECT z.id, sample.category FROM warehouse_zones z
JOIN (
    SELECT 'A' AS code, 'PACKAGING' AS category
    UNION ALL SELECT 'A','OTHER'
    UNION ALL SELECT 'A','FASHION'
    UNION ALL SELECT 'B','ELECTRONIC'
    UNION ALL SELECT 'C','COSMETIC'
    UNION ALL SELECT 'C','PHARMA'
) sample ON sample.code = z.zone_code;

UPDATE products p JOIN warehouse_zones z
    ON z.zone_code = CASE WHEN p.category = 'ELECTRONIC' THEN 'B' ELSE 'A' END
SET p.preferred_zone_id = z.id,
    p.weight_kg = CASE p.id WHEN 1 THEN 2.500 WHEN 2 THEN 0.250
        WHEN 3 THEN 6.000 WHEN 4 THEN 0.500 WHEN 5 THEN 1.200 END,
    p.master_carton_description = CASE p.id
        WHEN 1 THEN 'Một thùng giấy theo đơn vị lưu kho'
        WHEN 2 THEN 'Một hộp carton theo đơn vị lưu kho'
        WHEN 3 THEN 'Một thùng chai nhựa 500 ml'
        WHEN 4 THEN 'Một gói túi đóng gói'
        WHEN 5 THEN 'Một hộp router, bảo vệ chống va đập' END,
    p.is_fragile = (p.category = 'ELECTRONIC'),
    p.min_stock_quantity = 100, p.max_stock_quantity = 5000
WHERE p.id IN (1,2,3,4,5);

UPDATE transport_vehicles
SET vehicle_type = CASE plate_number
        WHEN '51D-894.22' THEN 'Xe tải 2.5 tấn'
        WHEN '29C-774.19' THEN 'Xe tải 3.5 tấn'
        WHEN '51D-892.44' THEN 'Xe tải 1.5 tấn' END,
    carrier_name = 'Vận tải SGU (mẫu)',
    capacity_tons = CASE plate_number
        WHEN '51D-894.22' THEN 2.50 WHEN '29C-774.19' THEN 3.50
        WHEN '51D-892.44' THEN 1.50 END
WHERE plate_number IN ('51D-894.22','29C-774.19','51D-892.44');
UPDATE transport_vehicles SET carrier_name = 'Vận tải SGU'
WHERE carrier_name = 'Vận tải Tân Bình';

UPDATE inbound_receipts r JOIN transport_vehicles v ON v.id = r.vehicle_id
SET r.vehicle_type = v.vehicle_type,
    r.time_slot = CASE WHEN HOUR(r.expected_at) < 12 THEN 'MORNING' ELSE 'AFTERNOON' END;
UPDATE inbound_receipts SET dock_code = 'D-01' WHERE id = 1;
UPDATE inbound_receipts SET dock_code = 'D-02' WHERE id = 3;
UPDATE outbound_orders SET note = CASE id
    WHEN 1 THEN 'Đơn mẫu đã giao và đã xác nhận thu COD'
    WHEN 2 THEN 'Đơn mẫu đang chờ lấy hàng; đã dành 5 thùng từ tồn kho' END
WHERE id IN (1,2);

-- Monthly invoice periods are complete calendar months and do not overlap.
-- Historical amounts are retained; the 50k/m3 plan prices start on 2026-12-03.
UPDATE invoices SET period_start = '2026-10-01', period_end = '2026-10-31',
    due_date = '2026-11-15' WHERE id IN (1,2);
UPDATE invoices SET invoice_code = 'INV-202611-AP01',
    description = 'Phí dịch vụ kho tháng 11/2026',
    period_start = '2026-11-01', period_end = '2026-11-30',
    due_date = '2026-12-15', created_at = '2026-12-01 08:00:00' WHERE id = 3;
UPDATE invoices SET due_date = '2026-10-15' WHERE id = 4;
UPDATE payments SET transaction_ref = vnp_txn_ref
WHERE transaction_ref IS NULL AND payment_method = 'VNPAY';

UPDATE service_tariffs SET created_by = 1
WHERE code LIKE 'DEMO-%' OR code LIKE 'PLAN-%-MONTH-50K';
UPDATE service_tariffs SET status = 'ACTIVE'
WHERE code IN ('DEMO-INBOUND-UNIT','DEMO-OUTBOUND-UNIT');

-- One current 12-month contract per customer, linked to the monthly plan rate.
-- Dates follow the deployment year so the seed remains usable for a later demo.
INSERT INTO customer_contracts
    (customer_id,contract_code,service_package,capacity_m3,tariff_id,
     start_date,end_date,status,signed_at,created_by,note)
SELECT c.id, CONCAT('DEMO-HD-',c.customer_code), c.service_package, c.capacity_m3, t.id,
       MAKEDATE(YEAR(CURRENT_DATE),1),
       DATE_SUB(DATE_ADD(MAKEDATE(YEAR(CURRENT_DATE),1),INTERVAL 12 MONTH),INTERVAL 1 DAY),
       'ACTIVE', TIMESTAMP(MAKEDATE(YEAR(CURRENT_DATE),1),'09:00:00'), c.user_id,
       'Hợp đồng mẫu 12 tháng; phí thuê theo tháng, phí nhập/xuất tính riêng'
FROM customers c JOIN service_tariffs t
    ON t.code COLLATE utf8mb4_unicode_ci
       = CONCAT('PLAN-',c.service_package,'-MONTH-50K') COLLATE utf8mb4_unicode_ci
WHERE c.id IN (1,2,3);

COMMIT;

-- =====================================================================
-- Bundled migration: 20261203_03__register_existing_inventory_locations.sql
-- =====================================================================
-- Register legacy locations already referenced by inventory.
-- Does not move stock or reactivate locations/zones.
INSERT IGNORE INTO warehouse_locations (location_code,zone_id,rack_code,shelf_code,bin_code,status)
SELECT DISTINCT UPPER(TRIM(i.location_code)), z.id,
       SUBSTRING_INDEX(SUBSTRING_INDEX(UPPER(TRIM(i.location_code)),'-',2),'-',-1),
       SUBSTRING_INDEX(SUBSTRING_INDEX(UPPER(TRIM(i.location_code)),'-',3),'-',-1),
       SUBSTRING_INDEX(UPPER(TRIM(i.location_code)),'-',-1),
       'ACTIVE'
FROM inventory i
JOIN warehouse_zones z
  ON z.zone_code COLLATE utf8mb4_unicode_ci
     = SUBSTRING(UPPER(TRIM(i.location_code)),2,1) COLLATE utf8mb4_unicode_ci
WHERE z.status='ACTIVE'
  AND UPPER(TRIM(i.location_code)) REGEXP '^Z[A-Z]-[A-Z][0-9]{2}-S[0-9]{2}-B[0-9]{2}$';

-- Complete location foreign keys after registering the legacy sample BIN/Rack.
UPDATE inventory i JOIN warehouse_locations l
    ON l.location_code COLLATE utf8mb4_unicode_ci = i.location_code COLLATE utf8mb4_unicode_ci
SET i.zone_id = l.zone_id;

-- Reconstruct the sample stock history without claiming that pending inbound
-- or outbound events have already happened. Unexplained initial stock is an
-- explicit OPENING_BALANCE, rather than a fabricated confirmed receipt.
INSERT INTO inventory_movements
    (customer_id,product_id,inventory_id,movement_type,quantity_delta,
     quantity_before,quantity_after,location_to,reference_type,reference_id,actor_user_id,note,occurred_at)
SELECT i.customer_id,i.product_id,i.id,'INBOUND',ri.actual_quantity,0,ri.actual_quantity,
       ri.location_code,'INBOUND_RECEIPT',r.id,r.confirmed_by,'Nhập kho mẫu đã xác nhận',r.received_at
FROM inbound_receipts r JOIN inbound_receipt_items ri ON ri.receipt_id=r.id
JOIN inventory i ON i.customer_id=r.customer_id AND i.product_id=ri.product_id
WHERE r.id=1 AND r.status='CONFIRMED';

INSERT INTO inventory_movements
    (customer_id,product_id,inventory_id,movement_type,quantity_delta,
     quantity_before,quantity_after,location_from,reference_type,reference_id,note,occurred_at)
SELECT i.customer_id,i.product_id,i.id,'OUTBOUND',-oi.quantity_actual,
       i.quantity+oi.quantity_actual,i.quantity,i.location_code,'OUTBOUND_ORDER',o.id,
       'Xuất kho mẫu đã giao thành công',o.created_at
FROM outbound_orders o JOIN outbound_order_items oi ON oi.order_id=o.id
JOIN inventory i ON i.customer_id=o.customer_id AND i.product_id=oi.product_id
WHERE o.id=1 AND o.status='DELIVERED';

INSERT INTO inventory_movements
    (customer_id,product_id,inventory_id,movement_type,quantity_delta,
     quantity_before,quantity_after,location_to,reference_type,reference_id,note,occurred_at)
SELECT i.customer_id,i.product_id,i.id,'OPENING_BALANCE',i.quantity,0,i.quantity,
       i.location_code,'INVENTORY',i.id,'Số dư đầu kỳ từ dữ liệu mẫu, không phải phiếu nhập đang chờ',i.updated_at
FROM inventory i WHERE i.id IN (3,4,5);

-- Outbound collection instructions (2026-12-08)
-- Normalize outbound collection instructions only; invoice payments are unchanged.
UPDATE outbound_orders
SET payment_method = 'NO_COLLECTION'
WHERE id > 0 AND cod_amount = 0
  AND (payment_method IN ('VNPAY', 'PAID_EXTERNALLY', 'NO_CHARGE')
       OR (carrier = 'SELF_PICKUP' AND payment_method IS NULL));


-- Prepaid rental schema and fixed warehouse model (2026-12-08).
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
