package com.fssc.archive.framework.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.framework.config.MybatisPlusConfig;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;

class DatabaseCompatibilityIT {

    private static final String TABLE_PREFIX = "dev14_probe_";

    @Test
    void sameChecksPassOnConfiguredDatabase() throws Exception {
        String url = required("ARCHIVE_TEST_JDBC_URL");
        String username = required("ARCHIVE_TEST_JDBC_USERNAME");
        String password = required("ARCHIVE_TEST_JDBC_PASSWORD");
        String driver = required("ARCHIVE_TEST_JDBC_DRIVER");
        String type = required("ARCHIVE_TEST_DB_TYPE");
        assumeTrue(List.of("mysql", "dm", "kingbase", "kingbasees").contains(type.toLowerCase()),
                "兼容性验收仅配置 mysql/dm/kingbase/kingbasees");

        Class.forName(driver);
        DbType dbType = MybatisPlusConfig.resolveDbType(type);
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String table = TABLE_PREFIX + suffix;
        String identityTable = TABLE_PREFIX + "id_" + suffix;
        String genesisTable = TABLE_PREFIX + "gen_" + suffix;
        boolean tableCreated = false;
        boolean identityCreated = false;
        boolean genesisCreated = false;

        try (Connection connection = DriverManager.getConnection(url, username, password)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE TABLE " + table + " ("
                        + "id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL, payload VARCHAR(100) NOT NULL, "
                        + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
                tableCreated = true;
                statement.execute("INSERT INTO " + table + " (id, tenant_id, payload) VALUES "
                        + "(1, 1, '甲'), (2, 1, '乙'), (3, 1, '丙'), (4, 2, '其他租户')");

                statement.execute("CREATE TABLE " + identityTable + " (id BIGINT " + identityClause(dbType)
                        + " PRIMARY KEY, payload VARCHAR(100))");
                identityCreated = true;
                statement.execute("INSERT INTO " + identityTable + " (payload) VALUES ('identity')");
                try (ResultSet rows = statement.executeQuery("SELECT id FROM " + identityTable)) {
                    assertTrue(rows.next());
                    assertTrue(rows.getLong(1) > 0);
                }

                statement.execute("CREATE TABLE " + genesisTable + " ("
                        + "tenant_id BIGINT NOT NULL, chain_seq BIGINT NOT NULL, payload VARCHAR(100), "
                        + "CONSTRAINT " + genesisTable + "_uk UNIQUE (tenant_id, chain_seq))");
                genesisCreated = true;
                String genesisSql = switch (dbType) {
                    case MYSQL -> "INSERT IGNORE INTO " + genesisTable
                            + " (tenant_id, chain_seq, payload) VALUES (1, 0, 'genesis')";
                    case DM -> "MERGE INTO " + genesisTable + " target USING DUAL "
                            + "ON (target.tenant_id = 1 AND target.chain_seq = 0) "
                            + "WHEN NOT MATCHED THEN INSERT (tenant_id, chain_seq, payload) "
                            + "VALUES (1, 0, 'genesis')";
                    case KINGBASE_ES -> "INSERT INTO " + genesisTable
                            + " (tenant_id, chain_seq, payload) VALUES (1, 0, 'genesis') "
                            + "ON CONFLICT (tenant_id, chain_seq) DO NOTHING";
                    default -> throw new IllegalStateException("不支持的验收方言: " + dbType);
                };
                statement.execute(genesisSql);
                statement.execute(genesisSql);
                try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM " + genesisTable)) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getInt(1));
                }

                try (ResultSet rows = statement.executeQuery(
                        "SELECT EXTRACT(YEAR FROM CURRENT_TIMESTAMP), EXTRACT(MONTH FROM CURRENT_TIMESTAMP), "
                                + "CONCAT('%', '甲', '%') FROM " + table + " WHERE id = 1")) {
                    assertTrue(rows.next());
                    assertTrue(rows.getInt(1) >= 2020);
                    assertTrue(rows.getInt(2) >= 1 && rows.getInt(2) <= 12);
                    assertEquals("%甲%", rows.getString(3));
                }
            }

            MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
            interceptor.addInnerInterceptor(new PaginationInnerInterceptor(dbType));
            MybatisConfiguration configuration = new MybatisConfiguration(new Environment(
                    "compatibility", new JdbcTransactionFactory(), new UnpooledDataSource(driver, url, username, password)));
            configuration.setMapUnderscoreToCamelCase(true);
            configuration.addInterceptor(interceptor);
            configuration.addMapper(ProbeMapper.class);
            SqlSessionFactory factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
            try (SqlSession session = factory.openSession(true)) {
                ProbeMapper mapper = session.getMapper(ProbeMapper.class);
                Page<Map<String, Object>> first = mapper.selectPage(table, 1L, Page.of(1, 2));
                Page<Map<String, Object>> second = mapper.selectPage(table, 1L, Page.of(2, 2));
                assertEquals(3L, first.getTotal());
                assertEquals(2, first.getRecords().size());
                assertEquals(1, second.getRecords().size());
                assertEquals(1L, ((Number) first.getRecords().getFirst().get("id")).longValue());
                assertEquals(3L, ((Number) second.getRecords().getFirst().get("id")).longValue());
                assertFalse(first.getRecords().stream().anyMatch(row -> row.get("payload").equals("其他租户")));
            }

            verifyAppendOnly(connection, dbType, suffix);
        } finally {
            try (Connection cleanup = DriverManager.getConnection(url, username, password);
                    Statement statement = cleanup.createStatement()) {
                if (genesisCreated) statement.execute("DROP TABLE " + genesisTable);
                if (identityCreated) statement.execute("DROP TABLE " + identityTable);
                if (tableCreated) statement.execute("DROP TABLE " + table);
            }
        }
    }

    private static void verifyAppendOnly(Connection connection, DbType dbType, String suffix) throws SQLException {
        String table = TABLE_PREFIX + "audit_" + suffix;
        String updateTrigger = TABLE_PREFIX + "tu_" + suffix;
        String deleteTrigger = TABLE_PREFIX + "td_" + suffix;
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE " + table + " (id BIGINT PRIMARY KEY, payload VARCHAR(100))");
            statement.execute("INSERT INTO " + table + " VALUES (1, 'original')");
            if (dbType == DbType.MYSQL) {
                statement.execute(mysqlGuardTrigger(updateTrigger, table, "UPDATE"));
                statement.execute(mysqlGuardTrigger(deleteTrigger, table, "DELETE"));
            } else if (dbType == DbType.KINGBASE_ES) {
                statement.execute(kingbaseGuardTrigger(updateTrigger, table, "UPDATE"));
                statement.execute(kingbaseGuardTrigger(deleteTrigger, table, "DELETE"));
            } else {
                statement.execute(dmGuardTrigger(updateTrigger, table, "UPDATE"));
                statement.execute(dmGuardTrigger(deleteTrigger, table, "DELETE"));
            }
            assertThrows(SQLException.class,
                    () -> statement.execute("UPDATE " + table + " SET payload = 'changed' WHERE id = 1"));
            assertThrows(SQLException.class, () -> statement.execute("DELETE FROM " + table + " WHERE id = 1"));
        } finally {
            try (Connection cleanup = DriverManager.getConnection(
                    System.getenv("ARCHIVE_TEST_JDBC_URL"), System.getenv("ARCHIVE_TEST_JDBC_USERNAME"),
                    System.getenv("ARCHIVE_TEST_JDBC_PASSWORD"));
                    Statement statement = cleanup.createStatement()) {
                if (dbType == DbType.KINGBASE_ES) {
                    statement.execute("DROP TRIGGER IF EXISTS " + updateTrigger + " ON " + table);
                    statement.execute("DROP TRIGGER IF EXISTS " + deleteTrigger + " ON " + table);
                } else {
                    statement.execute("DROP TRIGGER IF EXISTS " + updateTrigger);
                    statement.execute("DROP TRIGGER IF EXISTS " + deleteTrigger);
                }
                statement.execute("DROP TABLE IF EXISTS " + table);
            }
        }
    }

    private static String mysqlGuardTrigger(String name, String table, String event) {
        return "CREATE TRIGGER " + name + " BEFORE " + event + " ON " + table
                + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit chain is append-only'";
    }

    private static String dmGuardTrigger(String name, String table, String event) {
        return "CREATE OR REPLACE TRIGGER " + name + " BEFORE " + event + " ON " + table
                + " FOR EACH ROW DECLARE blocked EXCEPTION; BEGIN RAISE blocked; END;";
    }

    private static String kingbaseGuardTrigger(String name, String table, String event) {
        return "CREATE OR REPLACE TRIGGER " + name + " BEFORE " + event + " ON " + table
                + " FOR EACH ROW BEGIN RAISE_APPLICATION_ERROR(-20000, 'audit chain is append-only'); END;";
    }

    private static String identityClause(DbType dbType) {
        return switch (dbType) {
            case MYSQL -> "AUTO_INCREMENT";
            case DM -> "IDENTITY(1,1)";
            case KINGBASE_ES -> "GENERATED BY DEFAULT AS IDENTITY";
            default -> throw new IllegalStateException("不支持的验收方言: " + dbType);
        };
    }

    private static String required(String name) {
        String value = System.getenv(name);
        assumeTrue(value != null && !value.isBlank(), "未配置 " + name + "，跳过真实数据库兼容性验收");
        return value;
    }

    interface ProbeMapper {
        @Select("SELECT id, tenant_id, payload, created_at FROM ${table} "
                + "WHERE tenant_id = #{tenantId} ORDER BY id")
        Page<Map<String, Object>> selectPage(@Param("table") String table, @Param("tenantId") long tenantId,
                Page<Map<String, Object>> page);
    }
}
