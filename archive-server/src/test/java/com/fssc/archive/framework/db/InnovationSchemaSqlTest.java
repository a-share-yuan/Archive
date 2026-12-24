package com.fssc.archive.framework.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class InnovationSchemaSqlTest {

    private static final Path SQL_DIRECTORY = Path.of(System.getProperty("user.dir"))
            .getParent().resolve("sql").resolve("信创");
    private static final Pattern TABLE_NAME = Pattern.compile("@TableName\\(\"([^\"]+)\"\\)");
    private static final Pattern CREATE_TABLE = Pattern.compile("CREATE TABLE ([a-z0-9_]+) \\(");
    private static final Pattern TABLE_BODY = Pattern.compile("CREATE TABLE [a-z0-9_]+ \\(([\\s\\S]*?)\\n\\);");

    /** 从按方言合并后的全量脚本中按源文件标记提取对应分段，保持与分版本脚本逐字节一致。 */
    private static String source(String engine, String filename) throws Exception {
        String merged = "V1.9.8_" + engine + "_archive_full.sql";
        String text = Files.readString(SQL_DIRECTORY.resolve(merged));
        String begin = "-- >>> BEGIN SOURCE: " + filename + "\n";
        String end = "\n-- <<< END SOURCE: " + filename;
        int from = text.indexOf(begin);
        assertTrue(from >= 0, merged + " 缺少分段起点: " + filename);
        int to = text.indexOf(end, from + begin.length());
        assertTrue(to >= 0, merged + " 缺少分段终点: " + filename);
        return text.substring(from + begin.length(), to);
    }

    private static String source(String filename) throws Exception {
        return source(filename.contains("KingbaseES") ? "KingbaseES" : "DM8", filename);
    }

    @Test
    void bothScriptsCoverEveryMappedTableAndExcludeBackfillTable() throws Exception {
        Set<String> mappedTables = mappedTables();
        assertTrue(mappedTables.size() >= 40);

        for (String engine : List.of("DM8", "KingbaseES")) {
            String baseName = "V1.9.8_" + engine + "_archive_schema.sql";
            Set<String> baseTables = createdTables(source(engine, baseName));
            assertEquals(45, baseTables.size(), baseName + " 表数量与在役结构不一致");
            assertFalse(baseTables.contains("op_archive_bak_backfill"));

            Set<String> tables = new HashSet<>(baseTables);
            for (String filename : engineScripts(engine)) {
                if (!filename.equals(baseName)) {
                    tables.addAll(createdTables(source(engine, filename)));
                }
            }
            assertTrue(tables.containsAll(mappedTables), engine + " 脚本缺少实体表: " + missing(mappedTables, tables));
        }
    }

    /** 第二轮新增的信创脚本按引擎归组，覆盖首次建库之外的新增表。 */
    private static List<String> engineScripts(String engine) {
        return List.of(
                "V1.9.8_" + engine + "_archive_schema.sql",
                "V2.1.0_" + engine + "_reports_once.sql",
                "V2.2.0_" + engine + "_box_operations_once.sql",
                "V2.3.0_" + engine + "_inventory_once.sql",
                "V2.4.0_" + engine + "_security_levels_once.sql",
                "V2.5.0_" + engine + "_preservation_integrity_once.sql",
                "V2.6.0_" + engine + "_receipts_once.sql",
                "V2.7.0_" + engine + "_search_index_enhance_once.sql",
                "V2.8.0_" + engine + "_archive_carrier_once.sql",
                "V2.8.0_" + engine + "_archive_type_config_once.sql",
                "V2.9.0_" + engine + "_logistics_once.sql",
                "V2.9.2_" + engine + "_archive_approval_once.sql");
    }

    @Test
    void scriptsUsePortableTypesDefaultsAndCommaSeparatedDefinitions() throws Exception {
        Pattern mysqlOnly = Pattern.compile("(?i)\\b(?:AUTO_INCREMENT|FULLTEXT|MEDIUMTEXT|LONGTEXT|MEDIUMBLOB|TINYINT|DATETIME)\\b"
                + "|\\bCOLLATE\\b|\\bON\\s+UPDATE\\b|\\bENGINE\\s*=|INSERT\\s+IGNORE|ON\\s+DUPLICATE\\s+KEY"
                + "|\\bLIMIT\\s+\\d|\\bNOW\\s*\\(");
        for (String filename : Set.of("V1.9.8_DM8_archive_schema.sql", "V1.9.8_KingbaseES_archive_schema.sql")) {
            String sql = source(filename);
            assertFalse(mysqlOnly.matcher(sql).find(), filename + " 仍含数据库专有结构或函数");
            assertTrue(sql.contains("field_type varchar(16) NOT NULL DEFAULT 'text'"));
            assertTrue(sql.contains("search_text CLOB NOT NULL"));
            assertTrue(sql.contains("create_time TIMESTAMP(6) NOT NULL"));
            assertFalse(sql.contains("SMALLINT(1)"));
            assertFalse(sql.contains("DEFAULT 'CLOB'"));

            Matcher bodies = TABLE_BODY.matcher(sql);
            int checked = 0;
            while (bodies.find()) {
                String[] lines = bodies.group(1).split("\\R");
                for (int i = 0; i < lines.length - 1; i++) {
                    if (!lines[i].isBlank()) {
                        assertTrue(lines[i].trim().endsWith(","), filename + " 列定义漏逗号: " + lines[i]);
                    }
                }
                checked++;
            }
            assertEquals(45, checked);
        }
    }

    @Test
    void dialectSpecificIdentityBinaryAndAuditGuardsArePresent() throws Exception {
        String dm = source("DM8", "V1.9.8_DM8_archive_schema.sql");
        assertEquals(45, occurrences(dm, "IDENTITY(1,1)"));
        assertTrue(dm.contains("tsa_token BLOB"));
        assertFalse(dm.contains("BYTEA"));
        assertTrue(dm.contains("DECLARE blocked EXCEPTION;"));
        assertAuditGuards(dm);

        String kingbase = source("KingbaseES", "V1.9.8_KingbaseES_archive_schema.sql");
        assertEquals(45, occurrences(kingbase, "GENERATED BY DEFAULT AS IDENTITY"));
        assertTrue(kingbase.contains("tsa_token BYTEA"));
        assertFalse(Pattern.compile("(?i)\\bBLOB\\b").matcher(kingbase).find());
        assertTrue(kingbase.contains("RAISE_APPLICATION_ERROR(-20000, 'audit chain is append-only')"));
        assertAuditGuards(kingbase);
    }

    @Test
    void criticalUniqueConstraintsAndIndexesArePreserved() throws Exception {
        for (String filename : Set.of("V1.9.8_DM8_archive_schema.sql", "V1.9.8_KingbaseES_archive_schema.sql")) {
            String sql = source(filename);
            for (String required : Set.of(
                    "CONSTRAINT uk_audit_chain_seq UNIQUE (tenant_id,chain_seq)",
                    "CONSTRAINT uk_tenant_archive_no UNIQUE (tenant_id,archive_no)",
                    "CONSTRAINT uk_tenant_kind_voucher UNIQUE (tenant_id,voucher_kind,voucher_unique_no)",
                    "CONSTRAINT uk_role_menu UNIQUE (role_code,menu_code)",
                    "CREATE INDEX idx_audit_chain_time ON ar_audit_log_chain (tenant_id,create_time,id)",
                    "CREATE INDEX idx_tenant_shelf ON ar_archive_box (tenant_id,shelf_id)")) {
                assertTrue(sql.contains(required), filename + " 缺少约束或索引: " + required);
            }
        }
    }

    private static Set<String> mappedTables() throws Exception {
        Path sourceRoot = Path.of(System.getProperty("user.dir")).resolve("src").resolve("main").resolve("java");
        Set<String> tables = new HashSet<>();
        try (var paths = Files.walk(sourceRoot)) {
            for (Path path : paths.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher matcher = TABLE_NAME.matcher(Files.readString(path));
                while (matcher.find()) {
                    tables.add(matcher.group(1));
                }
            }
        }
        return tables;
    }

    private static Set<String> createdTables(String sql) {
        Set<String> tables = new HashSet<>();
        Matcher matcher = CREATE_TABLE.matcher(sql);
        while (matcher.find()) {
            tables.add(matcher.group(1));
        }
        return tables;
    }

    private static Set<String> missing(Set<String> expected, Set<String> actual) {
        Set<String> missing = new HashSet<>(expected);
        missing.removeAll(actual);
        return missing;
    }

    private static int occurrences(String text, String token) {
        int count = 0;
        int offset = 0;
        while ((offset = text.indexOf(token, offset)) >= 0) {
            count++;
            offset += token.length();
        }
        return count;
    }

    private static void assertAuditGuards(String sql) {
        assertTrue(sql.contains("CREATE OR REPLACE TRIGGER tr_ar_audit_chain_no_update BEFORE UPDATE ON ar_audit_log_chain"));
        assertTrue(sql.contains("CREATE OR REPLACE TRIGGER tr_ar_audit_chain_no_delete BEFORE DELETE ON ar_audit_log_chain"));
    }
}
