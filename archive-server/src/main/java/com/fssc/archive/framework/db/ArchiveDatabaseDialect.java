package com.fssc.archive.framework.db;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.framework.config.MybatisPlusConfig;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

@Component
public class ArchiveDatabaseDialect {

    private final DbType dbType;

    public ArchiveDatabaseDialect(@Value("${fssc.db.type:mysql}") String type) {
        this.dbType = MybatisPlusConfig.resolveDbType(type);
    }

    public DbType dbType() {
        return dbType;
    }

    public boolean isMysql() {
        return dbType == DbType.MYSQL;
    }

    public boolean isDm() {
        return dbType == DbType.DM;
    }

    public boolean isKingbase() {
        return dbType == DbType.KINGBASE_ES;
    }

    public String fullTextPredicate(String alias, String keywordParameter) {
        if (isMysql()) {
            return "MATCH(" + alias + ".search_text) AGAINST (" + keywordParameter + " IN BOOLEAN MODE)";
        }
        return alias + ".search_text LIKE CONCAT('%', " + keywordParameter + ", '%')";
    }

    public static <T> List<T> selectTop(BaseMapper<T> mapper, Wrapper<T> query, int size) {
        if (size <= 0) {
            return List.of();
        }
        Page<T> page = Page.of(1, size);
        page.setSearchCount(false);
        return mapper.selectPage(page, query).getRecords();
    }

    public static <T> T selectFirst(BaseMapper<T> mapper, Wrapper<T> query) {
        List<T> rows = selectTop(mapper, query, 1);
        return rows.isEmpty() ? null : rows.getFirst();
    }
}
