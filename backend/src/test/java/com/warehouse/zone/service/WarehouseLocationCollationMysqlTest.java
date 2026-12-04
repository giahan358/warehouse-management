package com.warehouse.zone.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
class WarehouseLocationCollationMysqlTest {
    @org.junit.jupiter.api.Test
    void legacyLocationMigrationRegistersReferencedLocationsWithoutReactivatingDisabledOnes() throws Exception {
        try (var connection = DriverManager.getConnection(System.getProperty("mysql.integration.url"),
                System.getProperty("mysql.integration.username", "root"),
                System.getProperty("mysql.integration.password", ""));
             var statement = connection.createStatement()) {
            statement.execute("CREATE TEMPORARY TABLE warehouse_zones(id BIGINT,zone_code VARCHAR(5) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci,status VARCHAR(20))");
            statement.execute("CREATE TEMPORARY TABLE warehouse_locations(id BIGINT AUTO_INCREMENT PRIMARY KEY,location_code VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci UNIQUE,zone_id BIGINT,rack_code VARCHAR(10),shelf_code VARCHAR(10),bin_code VARCHAR(10),status VARCHAR(20))");
            statement.execute("CREATE TEMPORARY TABLE inventory(location_code VARCHAR(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci)");
            statement.execute("INSERT INTO warehouse_zones VALUES(1,'A','ACTIVE'),(2,'B','ACTIVE'),(3,'C','INACTIVE')");
            statement.execute("INSERT INTO warehouse_locations(location_code,zone_id,rack_code,shelf_code,bin_code,status) VALUES('ZA-R02-S01-B01',1,'R02','S01','B01','INACTIVE')");
            statement.execute("INSERT INTO inventory VALUES('ZA-R04-S02-B12'),('za-r04-s02-b12'),('ZB-E01-S01-B04'),('ZA-R02-S01-B01'),('ZC-R01-S01-B01'),('ZZ-R01-S01-B01')");
            var resource = new org.springframework.core.io.support.EncodedResource(
                    new org.springframework.core.io.FileSystemResource("../docs/migrations/20261203_03__register_existing_inventory_locations.sql"), "UTF-8");
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection, resource);
            org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection, resource);
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            assertEquals(3, jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_locations", Integer.class));
            assertEquals("INACTIVE", jdbc.queryForObject("SELECT status FROM warehouse_locations WHERE location_code='ZA-R02-S01-B01'", String.class));
            assertEquals("E01", jdbc.queryForObject("SELECT rack_code FROM warehouse_locations WHERE location_code='ZB-E01-S01-B04'", String.class));
            var service = new WarehouseZoneCapacityService(jdbc);
            service.ensureLocationActive("ZA-R04-S02-B12");
            service.ensureLocationActive("ZB-E01-S01-B04");
            assertThrows(com.warehouse.common.exception.BusinessException.class,
                    () -> service.ensureLocationActive("ZA-R02-S01-B01"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void allocationWorksWithMixedLocationCollations(boolean reverse) throws Exception {
        // Connection-local temporary tables reproduce legacy DBs without changing
        // the actual warehouse tables or their collations.
        try (var connection = DriverManager.getConnection(System.getProperty("mysql.integration.url"),
                System.getProperty("mysql.integration.username", "root"),
                System.getProperty("mysql.integration.password", ""));
             var statement = connection.createStatement()) {
            String inventoryCollation = reverse ? "utf8mb4_0900_ai_ci" : "utf8mb4_unicode_ci";
            String locationCollation = reverse ? "utf8mb4_unicode_ci" : "utf8mb4_0900_ai_ci";
            statement.execute("CREATE TEMPORARY TABLE warehouse_zones(id BIGINT,zone_code VARCHAR(5),status VARCHAR(20))");
            statement.execute("CREATE TEMPORARY TABLE warehouse_locations(zone_id BIGINT,location_code VARCHAR(50) CHARACTER SET utf8mb4 COLLATE " + locationCollation + ",status VARCHAR(20))");
            statement.execute("CREATE TEMPORARY TABLE inventory(location_code VARCHAR(50) CHARACTER SET utf8mb4 COLLATE " + inventoryCollation + ")");
            statement.execute("INSERT INTO warehouse_zones VALUES(1,'A','ACTIVE')");
            statement.execute("INSERT INTO warehouse_locations VALUES(1,'ZA-R01-S01-B01','ACTIVE'),(1,'ZA-R01-S01-B02','ACTIVE')");
            statement.execute("INSERT INTO inventory VALUES('za-r01-s01-b01')");
            assertThrows(SQLException.class, () -> statement.executeQuery(
                    "SELECT COUNT(*) FROM inventory i JOIN warehouse_locations l ON i.location_code=l.location_code"));
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            var service = new WarehouseZoneCapacityService(jdbc);
            var assignment = service.assignAutomaticLocation(1L, BigDecimal.ONE, Map.of(), Map.of(), false);
            assertEquals("ZA-R01-S01-B02", assignment.locationCode());
            assertEquals(1L, assignment.zoneId());
            // Planned items are still included when choosing the next location.
            assertEquals("ZA-R01-S01-B01", service.assignAutomaticLocation(1L, BigDecimal.ONE,
                    Map.of(), Map.of("ZA-R01-S01-B02", 2), false).locationCode());
        }
    }
}
