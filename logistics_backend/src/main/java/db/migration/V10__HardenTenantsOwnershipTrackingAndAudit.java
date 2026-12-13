package db.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * V10: Enforces composite per-organization uniqueness across master and operational tables,
 * adds shipment customer ownership and unguessable public receiver tracking tokens,
 * and adds tamper-evident HMAC and client context columns to audit history tables.
 */
public class V10__HardenTenantsOwnershipTrackingAndAudit extends BaseJavaMigration {

    private static final List<String> TENANT_UNIQUE_TABLES = List.of(
            "locations",
            "vehicles",
            "shipments",
            "orders",
            "inventory_items"
    );

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String productName = conn.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        boolean isH2 = productName.contains("h2");

        dropLegacyGlobalUniqueIndexes(conn, isH2);
        createCompositeTenantUniqueIndexes(conn);
        addShipmentOwnershipAndPublicTrackingToken(conn, isH2);
        addAuditIntegrityColumns(conn);
    }

    private void dropLegacyGlobalUniqueIndexes(Connection conn, boolean isH2) throws SQLException {
        for (String table : TENANT_UNIQUE_TABLES) {
            List<String> legacyUniqueNames = findLegacyNonTenantUniqueNames(conn, table, isH2);
            for (String name : legacyUniqueNames) {
                String sql = isH2
                        ? "ALTER TABLE " + table + " DROP CONSTRAINT IF EXISTS \"" + name.replace("\"", "") + "\""
                        : "ALTER TABLE " + table + " DROP INDEX `" + name.replace("`", "") + "`";
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute(sql);
                }
            }
        }
    }

    private List<String> findLegacyNonTenantUniqueNames(Connection conn, String table, boolean isH2)
            throws SQLException {
        List<String> candidates = new ArrayList<>();
        String query = isH2
                ? "SELECT DISTINCT tc.CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc "
                  + "WHERE LOWER(tc.TABLE_NAME) = ? AND tc.CONSTRAINT_TYPE = 'UNIQUE'"
                : "SELECT DISTINCT s.INDEX_NAME FROM INFORMATION_SCHEMA.STATISTICS s "
                  + "WHERE s.TABLE_SCHEMA = DATABASE() AND LOWER(s.TABLE_NAME) = ? "
                  + "AND s.NON_UNIQUE = 0 AND s.INDEX_NAME <> 'PRIMARY'";

        try (PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String name = rs.getString(1);
                    if (name != null && !hasOrganizationColumn(conn, table, name, isH2)) {
                        candidates.add(name);
                    }
                }
            }
        }
        return candidates;
    }

    private boolean hasOrganizationColumn(Connection conn, String table, String constraintOrIndexName, boolean isH2)
            throws SQLException {
        String query = isH2
                ? "SELECT COUNT(*) FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE "
                  + "WHERE LOWER(TABLE_NAME) = ? AND CONSTRAINT_NAME = ? AND LOWER(COLUMN_NAME) = 'organization_id'"
                : "SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS "
                  + "WHERE TABLE_SCHEMA = DATABASE() AND LOWER(TABLE_NAME) = ? AND INDEX_NAME = ? "
                  + "AND LOWER(COLUMN_NAME) = 'organization_id'";
        try (PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, table);
            ps.setString(2, constraintOrIndexName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private void createCompositeTenantUniqueIndexes(Connection conn) throws SQLException {
        List<String> ddl = List.of(
                "CREATE UNIQUE INDEX uq_locations_org_city ON locations (organization_id, city)",
                "CREATE UNIQUE INDEX uq_locations_org_code ON locations (organization_id, code)",
                "CREATE UNIQUE INDEX uq_vehicles_org_code ON vehicles (organization_id, vehicle_code)",
                "CREATE UNIQUE INDEX uq_vehicles_org_reg ON vehicles (organization_id, registration_number)",
                "CREATE UNIQUE INDEX uq_shipments_org_code ON shipments (organization_id, shipment_code)",
                "CREATE UNIQUE INDEX uq_orders_org_ref ON orders (organization_id, order_reference)",
                "CREATE UNIQUE INDEX uq_inventory_org_sku_wh ON inventory_items (organization_id, sku, warehouse_code)"
        );
        for (String sql : ddl) {
            try (Statement stmt = conn.createStatement()) {
                stmt.execute(sql);
            }
        }
    }

    private void addShipmentOwnershipAndPublicTrackingToken(Connection conn, boolean isH2) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE shipments ADD COLUMN owner_user_id BIGINT NULL");
            stmt.execute("ALTER TABLE shipments ADD COLUMN public_tracking_token VARCHAR(36) NULL");
            stmt.execute("UPDATE shipments s SET owner_user_id = "
                    + "(SELECT o.owner_user_id FROM orders o WHERE o.id = s.order_id) "
                    + "WHERE s.order_id IS NOT NULL AND s.owner_user_id IS NULL");
        }

        List<Long> shipmentIds = new ArrayList<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT id FROM shipments WHERE public_tracking_token IS NULL")) {
            while (rs.next()) {
                shipmentIds.add(rs.getLong(1));
            }
        }
        if (!shipmentIds.isEmpty()) {
            try (PreparedStatement update = conn.prepareStatement(
                    "UPDATE shipments SET public_tracking_token = ? WHERE id = ?")) {
                for (Long id : shipmentIds) {
                    update.setString(1, UUID.randomUUID().toString());
                    update.setLong(2, id);
                    update.addBatch();
                }
                update.executeBatch();
            }
        }

        try (Statement stmt = conn.createStatement()) {
            String notNullSql = isH2
                    ? "ALTER TABLE shipments ALTER COLUMN public_tracking_token SET NOT NULL"
                    : "ALTER TABLE shipments MODIFY COLUMN public_tracking_token VARCHAR(36) NOT NULL";
            stmt.execute(notNullSql);
            stmt.execute("CREATE UNIQUE INDEX uq_shipments_public_tracking_token ON shipments (public_tracking_token)");
            stmt.execute("CREATE INDEX idx_shipments_owner ON shipments (organization_id, owner_user_id)");
            stmt.execute("ALTER TABLE shipments ADD CONSTRAINT fk_shipments_owner_user "
                    + "FOREIGN KEY (owner_user_id) REFERENCES users(id)");
        }
    }

    private void addAuditIntegrityColumns(Connection conn) throws SQLException {
        try (Statement stmt = conn.createStatement()) {
            stmt.execute("ALTER TABLE operational_audit_history ADD COLUMN ip_address VARCHAR(64) NULL");
            stmt.execute("ALTER TABLE operational_audit_history ADD COLUMN user_agent VARCHAR(255) NULL");
            stmt.execute("ALTER TABLE operational_audit_history ADD COLUMN entry_hmac VARCHAR(64) NULL");
            stmt.execute("ALTER TABLE security_audit_logs ADD COLUMN entry_hmac VARCHAR(64) NULL");
        }
    }
}
