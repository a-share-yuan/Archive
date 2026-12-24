package com.fssc.archive.framework.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class InnovationSeedSqlTest {

    private static final Path SQL_DIRECTORY = Path.of(System.getProperty("user.dir"))
            .getParent().resolve("sql").resolve("信创");
    private static final String DM_SEED = "V1.9.8_DM8_archive_seed.sql";
    private static final String KINGBASE_SEED = "V1.9.8_KingbaseES_archive_seed.sql";
    private static final Pattern INSERT_TARGET = Pattern.compile("(?i)^INSERT\\s+INTO\\s+([a-z0-9_]+)");

    /** 从按方言合并后的全量脚本中按源文件标记提取对应分段，保持与分版本脚本逐字节一致。 */
    private static String source(String filename) throws Exception {
        String engine = filename.contains("KingbaseES") ? "KingbaseES" : "DM8";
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

    @Test
    void bothSeedsCarryTheSameConfigurationRowsPerTable() throws Exception {
        Map<String, Integer> expected = Map.of(
                "ar_archive_rule", 2,
                "sys_security_config", 11,
                "sys_role", 5,
                "sys_admin_group", 1,
                "sys_menu", 15,
                "sys_permission", 16,
                "sys_role_menu", 6,
                "sys_role_permission", 4,
                "ar_metadata_template", 1,
                "ar_archive_no_rule", 1);
        for (String seed : List.of(DM_SEED, KINGBASE_SEED)) {
            List<String> statements = statements(source(seed));
            assertEquals(62, statements.size(), seed + " 语句数量");
            Map<String, Integer> counts = new TreeMap<>();
            for (String statement : statements) {
                Matcher matcher = INSERT_TARGET.matcher(statement);
                assertTrue(matcher.find(), seed + " 无法识别目标表: " + statement);
                counts.merge(matcher.group(1), 1, Integer::sum);
            }
            assertEquals(expected, counts, seed + " 各表初始化行数");
        }
    }

    @Test
    void seedsExcludeAccountsAndCredentials() throws Exception {
        Pattern forbidden = Pattern.compile("(?i)\\bsys_user\\b|\\bsys_user_role\\b|sys_admin_group_member"
                + "|\\$2[aby]\\$|\\bNOW\\s*\\(|INSERT\\s+IGNORE|ON\\s+DUPLICATE\\s+KEY|\\bDATE_FORMAT\\s*\\(");
        for (String seed : List.of(DM_SEED, KINGBASE_SEED)) {
            String sql = source(seed);
            assertFalse(forbidden.matcher(sql).find(), seed + " 含账号行或 MySQL 专有语法");
            assertFalse(sql.contains("`"), seed + " 含 MySQL 反引号");
            assertTrue(sql.contains("CURRENT_TIMESTAMP"), seed + " 未使用可移植时间函数");
        }
    }

    @Test
    void dmSuppliesDualForConstantSelectsWhileKingbaseOmitsIt() throws Exception {
        String dm = source(DM_SEED);
        String kingbase = source(KINGBASE_SEED);

        long dmWithDual = 0;
        for (String statement : statements(dm)) {
            String head = head(statement);
            if (!head.toUpperCase().contains("SELECT")) {
                continue;
            }
            assertTrue(head.matches("(?is).*\\bFROM\\s+\\w+.*"), "DM 语句缺少 FROM: " + head);
            if (head.toUpperCase().contains("FROM DUAL")) {
                dmWithDual++;
            }
        }
        assertEquals(50, dmWithDual, "DM 常量 SELECT 应逐条补齐 FROM DUAL");

        long kingbaseWithoutFrom = 0;
        for (String statement : statements(kingbase)) {
            String head = head(statement);
            assertFalse(head.toUpperCase().contains("FROM DUAL"), "Kingbase 不支持 DUAL: " + head);
            if (head.toUpperCase().contains("SELECT") && !head.matches("(?is).*\\bFROM\\s+\\w+.*")) {
                kingbaseWithoutFrom++;
            }
        }
        assertEquals(50, kingbaseWithoutFrom, "Kingbase 常量 SELECT 应保持无 FROM");
    }

    @Test
    void bothSeedsAreIdenticalApartFromDual() throws Exception {
        List<String> dm = normalizedStatements(DM_SEED);
        List<String> kingbase = normalizedStatements(KINGBASE_SEED);
        assertEquals(62, dm.size());
        assertEquals(dm, kingbase);
    }

    private static List<String> statements(String sql) {
        List<String> statements = new ArrayList<>();
        for (String raw : sql.split(";")) {
            String trimmed = raw.replaceAll("(?m)^\\s*--[^\\n]*\\n?", "").trim();
            if (!trimmed.isEmpty()) {
                statements.add(trimmed);
            }
        }
        return statements;
    }

    private static List<String> normalizedStatements(String seed) throws Exception {
        List<String> normalized = new ArrayList<>();
        for (String statement : statements(source(seed))) {
            normalized.add(statement.replaceAll("(?i)FROM\\s+DUAL", " ").replaceAll("\\s+", " ").trim());
        }
        return normalized;
    }

    private static String head(String statement) {
        return statement.split("(?i)WHERE\\s+NOT\\s+EXISTS")[0];
    }
}
