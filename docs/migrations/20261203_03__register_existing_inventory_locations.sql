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
