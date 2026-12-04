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
