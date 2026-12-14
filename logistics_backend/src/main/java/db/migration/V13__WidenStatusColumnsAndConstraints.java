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
 * Widens orders.status and shipments.status to VARCHAR(30) and updates the V8
 * CHECK constraints to include OUT_FOR_DELIVERY, RTO_REQUESTED, and RTO_COMPLETED
 * using dialect-safe DDL for both H2 and MySQL 8.0.
 */
public class V13__WidenStatusColumnsAndConstraints extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection conn = context.getConnection();
        String product = conn.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        boolean isH2 = product.contains("h2");

        try (Statement stmt = conn.createStatement()) {
            if (isH2) {
                stmt.execute("ALTER TABLE orders ALTER COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING'");
                stmt.execute("ALTER TABLE shipments ALTER COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING'");
                stmt.execute("ALTER TABLE orders DROP CONSTRAINT IF EXISTS chk_orders_status");
                stmt.execute("ALTER TABLE shipments DROP CONSTRAINT IF EXISTS chk_shipments_status");
            } else {
                stmt.execute("ALTER TABLE orders MODIFY COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING'");
                stmt.execute("ALTER TABLE shipments MODIFY COLUMN status VARCHAR(30) NOT NULL DEFAULT 'PENDING'");
                if (constraintExists(conn, "orders", "chk_orders_status")) {
                    stmt.execute("ALTER TABLE orders DROP CHECK chk_orders_status");
                }
                if (constraintExists(conn, "shipments", "chk_shipments_status")) {
                    stmt.execute("ALTER TABLE shipments DROP CHECK chk_shipments_status");
                }
            }

            stmt.execute(
                    "ALTER TABLE orders ADD CONSTRAINT chk_orders_status CHECK (status IN "
                    + "('PENDING', 'CONFIRMED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', "
                    + "'RTO_REQUESTED', 'RTO_COMPLETED', 'DELIVERED', 'CANCELLED'))");
            stmt.execute(
                    "ALTER TABLE shipments ADD CONSTRAINT chk_shipments_status CHECK (status IN "
                    + "('PENDING', 'IN_TRANSIT', 'OUT_FOR_DELIVERY', "
                    + "'RTO_REQUESTED', 'RTO_COMPLETED', 'DELIVERED', 'CANCELLED'))");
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
}
