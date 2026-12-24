package com.fssc.archive.framework.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fssc.archive.framework.tenant.FsscTenantLineHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MybatisPlusConfigTest {

    @Test
    void tenantFilteringRunsBeforeConfiguredPaginationDialect() {
        MybatisPlusConfig config = new MybatisPlusConfig();
        ReflectionTestUtils.setField(config, "dbType", "kingbasees");

        MybatisPlusInterceptor interceptor = config.mybatisPlusInterceptor(mock(FsscTenantLineHandler.class));

        assertEquals(2, interceptor.getInterceptors().size());
        assertInstanceOf(TenantLineInnerInterceptor.class, interceptor.getInterceptors().getFirst());
        PaginationInnerInterceptor pagination =
                assertInstanceOf(PaginationInnerInterceptor.class, interceptor.getInterceptors().get(1));
        assertEquals(DbType.KINGBASE_ES, pagination.getDbType());
    }
}
