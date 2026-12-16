package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;

/**
 * Adds DELAYED to order/shipment status CHECK constraints and creates missing composite
 * indexes for tenant-filtered queries and ordering in both H2 and MySQL 8.0.
 */
public class V14__HardeningStateConstraintsAndIndexes extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String product = conn.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        boolean isH2 = product.contains("h2");

        try (Statement stmt = conn.createStatement()) {
            if (isH2) {
                stmt.execute("ALTER TABLE orders DROP CONSTRAINT IF EXISTS chk_orders_status");
                stmt.execute("ALTER TABLE shipments DROP CONSTRAINT IF EXISTS chk_shipments_status");
            } else {
                if (constraintExists(conn, "orders", "chk_orders_status")) {
                    stmt.execute("ALTER TABLE orders DROP CHECK chk_orders_status");
                }
                if (constraintExists(conn, "shipments", "chk_shipments_status")) {
                    stmt.execute("ALTER TABLE shipments DROP CHECK chk_shipments_status");
                }
            }

            stmt.execute(
                    "ALTER TABLE orders ADD CONSTRAINT chk_orders_status CHECK (status IN "
                    + "('PENDING', 'CONFIRMED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELAYED', "
                    + "'RTO_REQUESTED', 'RTO_COMPLETED', 'DELIVERED', 'CANCELLED'))");
            stmt.execute(
                    "ALTER TABLE shipments ADD CONSTRAINT chk_shipments_status CHECK (status IN "
                    + "('PENDING', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', 'DELAYED', "
                    + "'RTO_REQUESTED', 'RTO_COMPLETED', 'DELIVERED', 'CANCELLED'))");

            ensureIndex(conn, stmt, isH2, "orders", "idx_orders_org_status", "organization_id, status");
            ensureIndex(conn, stmt, isH2, "orders", "idx_orders_org_created", "organization_id, created_at");
            ensureIndex(conn, stmt, isH2, "shipments", "idx_shipments_org_status", "organization_id, status");
            ensureIndex(conn, stmt, isH2, "shipments", "idx_shipments_org_created", "organization_id, created_at");
            ensureIndex(conn, stmt, isH2, "vehicles", "idx_vehicles_org_status", "organization_id, status");
            ensureIndex(conn, stmt, isH2, "inventory_items", "idx_inventory_org_stock_status", "organization_id, stock_status");
        }
    }

    private void ensureIndex(Connection conn, Statement stmt, boolean isH2,
                             String table, String indexName, String columns) throws SQLException {
        if (isH2) {
            stmt.execute("CREATE INDEX IF NOT EXISTS " + indexName + " ON " + table + " (" + columns + ")");
            return;
        }
        if (!indexExists(conn, table, indexName)) {
            stmt.execute("CREATE INDEX " + indexName + " ON " + table + " (" + columns + ")");
        }
    }

    private boolean constraintExists(Connection conn, String tableName, String constraintName) throws SQLException {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                + "WHERE CONSTRAINT_SCHEMA = DATABASE() "
                + "AND LOWER(TABLE_NAME) = ? AND LOWER(CONSTRAINT_NAME) = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tableName.toLowerCase(Locale.ROOT));
            ps.setString(2, constraintName.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private boolean indexExists(Connection conn, String tableName, String indexName) throws SQLException {
        String sql = "SELECT COUNT(*) FROM INFORMATION_SCHEMA.STATISTICS "
                + "WHERE TABLE_SCHEMA = DATABASE() "
                + "AND LOWER(TABLE_NAME) = ? AND LOWER(INDEX_NAME) = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tableName.toLowerCase(Locale.ROOT));
            ps.setString(2, indexName.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }
}
