package com.fssc.archive.framework.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.auth.entity.SysUser;
import com.fssc.archive.auth.mapper.SysUserMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchiveDatabaseDialectTest {

    @Test
    void resolvesSupportedDialectNames() {
        assertEquals(DbType.MYSQL, new ArchiveDatabaseDialect("mysql").dbType());
        assertEquals(DbType.DM, new ArchiveDatabaseDialect(" DM ").dbType());
        assertEquals(DbType.KINGBASE_ES, new ArchiveDatabaseDialect("kingbase").dbType());
        assertEquals(DbType.KINGBASE_ES, new ArchiveDatabaseDialect("KingbaseES").dbType());
        assertEquals(DbType.ORACLE, new ArchiveDatabaseDialect("oracle").dbType());
        assertEquals(DbType.POSTGRE_SQL, new ArchiveDatabaseDialect("pgsql").dbType());
    }

    @Test
    void rejectsUnknownOrBlankDialect() {
        assertThrows(IllegalArgumentException.class, () -> new ArchiveDatabaseDialect("unknown"));
        assertThrows(IllegalArgumentException.class, () -> new ArchiveDatabaseDialect(" "));
        assertThrows(IllegalArgumentException.class, () -> new ArchiveDatabaseDialect(null));
    }

    @Test
    void usesFullTextOnlyOnMysql() {
        assertTrue(new ArchiveDatabaseDialect("mysql")
                .fullTextPredicate("s", "#{keyword}").startsWith("MATCH(s.search_text)"));
        String portable = new ArchiveDatabaseDialect("dm").fullTextPredicate("s", "#{keyword}");
        assertEquals("s.search_text LIKE CONCAT('%', #{keyword}, '%')", portable);
        assertEquals(portable, new ArchiveDatabaseDialect("kingbase").fullTextPredicate("s", "#{keyword}"));
    }

    @Test
    void selectsTopThroughMybatisPlusPage() {
        SysUserMapper mapper = mock(SysUserMapper.class);
        LambdaQueryWrapper<SysUser> query = new LambdaQueryWrapper<>();
        SysUser row = new SysUser();
        when(mapper.selectPage(any(Page.class), same(query))).thenAnswer(invocation -> {
            Page<SysUser> page = invocation.getArgument(0);
            page.setRecords(List.of(row));
            return page;
        });

        assertSame(row, ArchiveDatabaseDialect.selectFirst(mapper, query));
        assertEquals(List.of(row), ArchiveDatabaseDialect.selectTop(mapper, query, 20));
    }

    @Test
    void nonPositiveLimitDoesNotQuery() {
        SysUserMapper mapper = mock(SysUserMapper.class);
        assertTrue(ArchiveDatabaseDialect.selectTop(mapper, new LambdaQueryWrapper<>(), 0).isEmpty());
        verifyNoInteractions(mapper);
    }

    @Test
    void emptyPageReturnsNull() {
        SysUserMapper mapper = mock(SysUserMapper.class);
        when(mapper.selectPage(any(Page.class), any())).thenReturn(new Page<>());
        assertNull(ArchiveDatabaseDialect.selectFirst(mapper, new LambdaQueryWrapper<>()));
    }
}
