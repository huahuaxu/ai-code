package com.demo.slowsql;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 复现「订单 + 用户」场景下慢 SQL：无合适索引时全表/大范围扫描 + 排序 + LIMIT。
 *
 * <p>对应慢 SQL 形态：
 * <pre>
 * SELECT * FROM orders o
 * LEFT JOIN users u ON o.user_id = u.user_id
 * WHERE o.status = 'PAID'
 *   AND o.created_at &gt;= ...
 *   AND o.created_at &lt;  ...
 * ORDER BY o.created_at DESC
 * LIMIT 100;
 * </pre>
 */
public final class SlowSqlReproducer {

    /** 调小可加快演示；调大可更明显拉开有无索引差距 */
    private static final int NUM_USERS = 20_000;
    private static final int NUM_ORDERS = 800_000;
    private static final int BATCH = 5_000;

    private static final String SLOW_SQL = ""
            + "SELECT o.order_id, o.user_id, o.status, o.created_at, o.amount, u.name "
            + "FROM orders o "
            + "LEFT JOIN users u ON o.user_id = u.user_id "
            + "WHERE o.status = 'PAID' "
            + "AND o.created_at >= ? AND o.created_at < ? "
            + "ORDER BY o.created_at DESC LIMIT 100";

    /** H2 的 EXPLAIN 需字面量，不能带 JDBC 占位符 */
    private static final String SLOW_SQL_FOR_EXPLAIN = ""
            + "SELECT o.order_id, o.user_id, o.status, o.created_at, o.amount, u.name "
            + "FROM orders o "
            + "LEFT JOIN users u ON o.user_id = u.user_id "
            + "WHERE o.status = 'PAID' "
            + "AND o.created_at >= TIMESTAMP '2024-01-01 00:00:00' "
            + "AND o.created_at < TIMESTAMP '2025-01-01 00:00:00' "
            + "ORDER BY o.created_at DESC LIMIT 100";

    public static void main(String[] args) throws Exception {
        printAnalysis();

        String url = "jdbc:h2:mem:slowdemo;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        try (Connection conn = DriverManager.getConnection(url, "sa", "")) {
            conn.setAutoCommit(false);
            setupSchema(conn);
            seedUsers(conn, NUM_USERS);
            seedOrders(conn, NUM_ORDERS, NUM_USERS);
            conn.commit();

            runOptionalAnalyze(conn);

            long t1Start = System.nanoTime();
            long t1Rows = runQuery(conn);
            long t1 = System.nanoTime() - t1Start;

            System.out.println("\n========== 无 (status, created_at) 复合索引 ==========");
            System.out.printf("耗时: %d ms，返回行数: %d%n", t1 / 1_000_000, t1Rows);
            explain(conn, SLOW_SQL_FOR_EXPLAIN);

            try (Statement st = conn.createStatement()) {
                st.execute("CREATE INDEX idx_orders_status_created ON orders (status, created_at DESC)");
            }
            conn.commit();

            long t2Start = System.nanoTime();
            long t2Rows = runQuery(conn);
            long t2 = System.nanoTime() - t2Start;

            System.out.println("\n========== 创建 idx_orders_status_created 后 ==========");
            System.out.printf("耗时: %d ms，返回行数: %d%n", t2 / 1_000_000, t2Rows);
            explain(conn, SLOW_SQL_FOR_EXPLAIN);

            if (t2 < t1 && t1 > 0) {
                System.out.printf("%n通常无索引会更慢（本机约 %.1fx）%n", (double) t1 / Math.max(t2, 1));
            }
        }
    }

    private static void printAnalysis() {
        System.out.println("""
                ========== 慢 SQL 原因分析（与上一则示例一致）==========
                1) 选择性谓词 + 范围条件：status='PAID' 且 created_at 落在一年区间。
                   若无 (status, created_at) 复合索引，优化器往往只能大范围扫描 orders。
                2) ORDER BY created_at DESC + LIMIT 100：
                   无法利用索引顺序时，需对大量候选行排序后再取前 100 行，CPU/内存开销大。
                3) SELECT *（本 demo 已改为显式列，避免 H2 对 * 的额外差异）：
                   宽行会放大 I/O；生产里 * 常使覆盖索引失效。
                4) LEFT JOIN users：若 user_id 无索引或统计不准，连接侧成本上升；
                   本 demo 在 users(user_id) 上建有主键，主要瓶颈在 orders 侧。
                5) 数据量与选择性：约 10% 为 PAID，约 1/3 订单落在查询时间窗内，
                   过滤后仍可达数万～数十万行量级，放大无索引代价。
                ============================================================
                """);
    }

    private static void setupSchema(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("DROP TABLE IF EXISTS orders");
            st.execute("DROP TABLE IF EXISTS users");
            st.execute("""
                    CREATE TABLE users (
                      user_id BIGINT PRIMARY KEY,
                      name VARCHAR(64) NOT NULL
                    )
                    """);
            // 故意不在 orders 上预先建 (status, created_at)，以复现慢路径
            st.execute("""
                    CREATE TABLE orders (
                      order_id BIGINT PRIMARY KEY,
                      user_id BIGINT NOT NULL,
                      status VARCHAR(16) NOT NULL,
                      created_at TIMESTAMP NOT NULL,
                      amount DECIMAL(12,2) NOT NULL,
                      CONSTRAINT fk_orders_user FOREIGN KEY (user_id) REFERENCES users(user_id)
                    )
                    """);
        }
    }

    private static void seedUsers(Connection conn, int n) throws SQLException {
        String sql = "INSERT INTO users (user_id, name) VALUES (?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (long i = 1; i <= n; i++) {
                ps.setLong(1, i);
                ps.setString(2, "user_" + i);
                ps.addBatch();
                if (i % BATCH == 0) {
                    ps.executeBatch();
                    conn.commit();
                }
            }
            ps.executeBatch();
        }
        conn.commit();
        System.out.println("已插入 users: " + n);
    }

    private static void seedOrders(Connection conn, int numOrders, int numUsers) throws SQLException {
        Random rnd = ThreadLocalRandom.current();
        long day2023 = LocalDate.of(2023, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        long day2026 = LocalDate.of(2026, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        long windowStart = LocalDate.of(2024, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        long windowEnd = LocalDate.of(2025, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        long span = day2026 - day2023;

        String sql = "INSERT INTO orders (order_id, user_id, status, created_at, amount) VALUES (?,?,?,?,?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (long oid = 1; oid <= numOrders; oid++) {
                long uid = 1 + rnd.nextInt(numUsers);
                String status = rnd.nextDouble() < 0.10 ? "PAID" : pickOtherStatus(rnd);
                long tsMs;
                if (rnd.nextDouble() < 0.33) {
                    tsMs = windowStart + (long) (rnd.nextDouble() * (windowEnd - windowStart));
                } else {
                    tsMs = day2023 + (long) (rnd.nextDouble() * span);
                }
                ps.setLong(1, oid);
                ps.setLong(2, uid);
                ps.setString(3, status);
                ps.setTimestamp(4, new java.sql.Timestamp(tsMs));
                ps.setBigDecimal(5, java.math.BigDecimal.valueOf(rnd.nextDouble() * 5000).setScale(2, java.math.RoundingMode.HALF_UP));
                ps.addBatch();
                if (oid % BATCH == 0) {
                    ps.executeBatch();
                    conn.commit();
                    if (oid % (10 * BATCH) == 0) {
                        System.out.println("  orders 已写入: " + oid);
                    }
                }
            }
            ps.executeBatch();
        }
        conn.commit();
        System.out.println("已插入 orders: " + numOrders);
    }

    private static String pickOtherStatus(Random rnd) {
        String[] s = {"NEW", "SHIPPED", "CANCELLED", "REFUND"};
        return s[rnd.nextInt(s.length)];
    }

    private static long runQuery(Connection conn) throws SQLException {
        long windowStart = LocalDate.of(2024, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        long windowEnd = LocalDate.of(2025, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        try (PreparedStatement ps = conn.prepareStatement(SLOW_SQL)) {
            ps.setTimestamp(1, new java.sql.Timestamp(windowStart));
            ps.setTimestamp(2, new java.sql.Timestamp(windowEnd));
            try (ResultSet rs = ps.executeQuery()) {
                long c = 0;
                while (rs.next()) {
                    c++;
                }
                return c;
            }
        }
    }

    private static void explain(Connection conn, String sql) throws SQLException {
        System.out.println("\nEXPLAIN PLAN:");
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("EXPLAIN " + sql)) {
            while (rs.next()) {
                System.out.println(rs.getString(1));
            }
        }
    }

    private static void runOptionalAnalyze(Connection conn) {
        try (Statement st = conn.createStatement()) {
            st.execute("ANALYZE");
        } catch (SQLException e) {
            // 部分 H2 版本/模式下可忽略，不影响「无索引慢」的对比
        }
    }
}
