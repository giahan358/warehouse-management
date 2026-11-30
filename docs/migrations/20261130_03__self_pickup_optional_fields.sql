-- SELF_PICKUP orders do not have a delivery address or a shipping payment method.
-- The Backend still validates that both fields are present for delivery carriers.
ALTER TABLE outbound_orders
    MODIFY COLUMN delivery_address VARCHAR(500) NULL,
    MODIFY COLUMN payment_method VARCHAR(20) NULL COMMENT 'COD, VNPAY; NULL for SELF_PICKUP';
