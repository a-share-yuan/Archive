package com.fssc.archive.framework.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fssc.archive.framework.tenant.FsscTenantLineHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis-Plus 配置。最关键的是【拦截器注册顺序】：
 * <pre>
 *   interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(handler)); // ① 租户：必须先
 *   interceptor.addInnerInterceptor(new PaginationInnerInterceptor(resolveDbType(dbType))); // ② 分页：必须后
 * </pre>
 * 顺序反转会导致分页 count 语句不带 tenant_id：列表仅含本租户数据，总数却覆盖全库，
 * 从而泄露其他租户的数据规模。
 */
@Configuration
public class MybatisPlusConfig {

    /**
     * 数据库方言配置：mysql、dm、kingbase/kingbasees、oracle、postgresql/pgsql。
     * 分页与租户拦截顺序不能反转，否则总数会跨租户统计。
     */
    @Value("${fssc.db.type:mysql}")
    private String dbType;

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(FsscTenantLineHandler tenantLineHandler) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // ① 多租户：所有业务表 SQL 自动追加 tenant_id 过滤（数据防线）
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(tenantLineHandler));
        // ② 分页：必须在租户拦截器之后，否则 count 不带 tenant_id
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(resolveDbType(dbType)));
        return interceptor;
    }

    /** 未知方言直接拒绝启动，避免按 MySQL 语法连接目标库。 */
    public static DbType resolveDbType(String type) {
        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("fssc.db.type 不能为空");
        }
        return switch (type.trim().toLowerCase()) {
            case "mysql" -> DbType.MYSQL;
            case "dm" -> DbType.DM;
            case "kingbase", "kingbasees" -> DbType.KINGBASE_ES;
            case "oracle" -> DbType.ORACLE;
            case "postgresql", "pgsql" -> DbType.POSTGRE_SQL;
            default -> throw new IllegalArgumentException("不支持的数据库方言: " + type);
        };
    }
}
