-- Read-only checks for the complete demo snapshot. Select the imported database
-- before running this file. Every issues value must be 0.
SELECT 'email_accounts_without_password' AS check_name, COUNT(*) AS issues
FROM users WHERE login_method='EMAIL' AND (password_hash IS NULL OR password_hash='')
UNION ALL
SELECT 'customer_capacity_not_matching_package',COUNT(*) FROM customers
WHERE capacity_m3 <> CASE service_package WHEN 'STANDARD' THEN 100 WHEN 'PRO' THEN 500 WHEN 'ENTERPRISE' THEN 1500 END
UNION ALL
SELECT 'inventory_missing_active_location',COUNT(*) FROM inventory i
LEFT JOIN warehouse_locations l ON l.location_code COLLATE utf8mb4_unicode_ci=i.location_code COLLATE utf8mb4_unicode_ci
LEFT JOIN warehouse_zones z ON z.id=l.zone_id
WHERE l.id IS NULL OR l.status<>'ACTIVE' OR z.id IS NULL OR z.status<>'ACTIVE' OR NOT (i.zone_id <=> l.zone_id)
UNION ALL
SELECT 'invalid_stock_quantities',COUNT(*) FROM inventory
WHERE quantity<0 OR allocated_quantity<0 OR allocated_quantity>quantity
UNION ALL
SELECT 'reserved_stock_not_matching_pending_orders',COUNT(*) FROM inventory i
LEFT JOIN (
    SELECT o.customer_id,oi.product_id,SUM(oi.quantity_requested) AS reserved
    FROM outbound_orders o JOIN outbound_order_items oi ON oi.order_id=o.id
    WHERE o.status='PENDING' GROUP BY o.customer_id,oi.product_id
) p ON p.customer_id=i.customer_id AND p.product_id=i.product_id
WHERE i.allocated_quantity<>COALESCE(p.reserved,0)
UNION ALL
SELECT 'invalid_product_dimensions_or_unit',COUNT(*) FROM products
WHERE length_cm<=0 OR width_cm<=0 OR height_cm<=0
    OR volume_m3<>ROUND(length_cm*width_cm*height_cm/1000000,6)
    OR unit NOT IN ('cái','chiếc','chai','hộp','thùng','gói','kiện')
UNION ALL
SELECT 'inbound_item_wrong_customer',COUNT(*) FROM inbound_receipt_items ri
JOIN inbound_receipts r ON r.id=ri.receipt_id JOIN products p ON p.id=ri.product_id
WHERE p.customer_id<>r.customer_id
UNION ALL
SELECT 'outbound_item_wrong_customer',COUNT(*) FROM outbound_order_items oi
JOIN outbound_orders o ON o.id=oi.order_id JOIN products p ON p.id=oi.product_id
WHERE p.customer_id<>o.customer_id
UNION ALL
SELECT 'confirmed_receipt_missing_confirmation',COUNT(*) FROM inbound_receipts r
WHERE r.status='CONFIRMED' AND (r.confirmed_by IS NULL OR r.received_at IS NULL
    OR EXISTS(SELECT 1 FROM inbound_receipt_items ri WHERE ri.receipt_id=r.id AND ri.actual_quantity IS NULL))
UNION ALL
SELECT 'invoice_amount_not_matching_items',COUNT(*) FROM invoices i
LEFT JOIN (SELECT invoice_id,SUM(line_amount) AS amount FROM invoice_items GROUP BY invoice_id) item_totals ON item_totals.invoice_id=i.id
WHERE i.amount<>COALESCE(item_totals.amount,0) OR i.total_amount<>i.amount+i.vat_amount
    OR i.vat_amount<>ROUND(i.amount*i.vat_rate/100,2)
UNION ALL
SELECT 'invoice_period_not_calendar_month',COUNT(*) FROM invoices
WHERE period_start IS NULL OR period_end IS NULL OR DAY(period_start)<>1 OR period_end<>LAST_DAY(period_start)
UNION ALL
SELECT 'overlapping_non_cancelled_invoices',COUNT(*) FROM invoices a
JOIN invoices b ON a.customer_id=b.customer_id AND a.id<b.id
    AND a.period_start<=b.period_end AND b.period_start<=a.period_end
WHERE a.status<>'CANCELLED' AND b.status<>'CANCELLED'
UNION ALL
SELECT 'paid_invoice_missing_successful_payment',COUNT(*) FROM invoices i
WHERE i.status='PAID' AND i.total_amount>COALESCE((SELECT SUM(p.amount) FROM payments p WHERE p.invoice_id=i.id AND p.status='SUCCESS'),0)
UNION ALL
SELECT 'customers_without_current_contract',COUNT(*) FROM customers c
WHERE NOT EXISTS (SELECT 1 FROM customer_contracts ct WHERE ct.customer_id=c.id
    AND ct.status='ACTIVE' AND ct.start_date<=CURRENT_DATE AND ct.end_date>=CURRENT_DATE)
UNION ALL
SELECT 'invalid_contract_term_or_package',COUNT(*) FROM customer_contracts
WHERE end_date<>DATE_SUB(DATE_ADD(start_date,INTERVAL 12 MONTH),INTERVAL 1 DAY)
    OR capacity_m3<>CASE service_package WHEN 'STANDARD' THEN 100 WHEN 'PRO' THEN 500 WHEN 'ENTERPRISE' THEN 1500 END
UNION ALL
SELECT 'inventory_history_not_matching_stock',COUNT(*) FROM inventory i
LEFT JOIN (SELECT inventory_id,SUM(quantity_delta) AS quantity FROM inventory_movements GROUP BY inventory_id) m ON m.inventory_id=i.id
WHERE i.quantity<>COALESCE(m.quantity,0)
UNION ALL
SELECT 'missing_active_monthly_package_prices',3-COUNT(*) FROM service_tariffs
WHERE code IN ('PLAN-STANDARD-MONTH-50K','PLAN-PRO-MONTH-50K','PLAN-ENTERPRISE-MONTH-50K')
    AND status='ACTIVE' AND unit='tháng';
