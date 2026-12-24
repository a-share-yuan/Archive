package com.fssc.archive.inbound.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.inbound.entity.ArVoucherChangeLog;

/** 票面变更留痕 Mapper。 */
@Mapper
public interface ArVoucherChangeLogMapper extends BaseMapper<ArVoucherChangeLog> {

    /**
     * 取某张凭证当前链尾（含租户条件，租户拦截器仍会再追加一次，等价无害）。
     * 用 {@code id} 兜底排序：同一微秒内的并发写入不会因为 changed_at 相同取错尾。
     */
    @Select("""
            SELECT * FROM ar_voucher_change_log
             WHERE tenant_id = #{tenantId} AND biz_type = #{bizType} AND biz_id = #{bizId}
             ORDER BY change_seq DESC, id DESC
             LIMIT 1
            """)
    ArVoucherChangeLog selectChainTail(@Param("tenantId") Long tenantId,
                                       @Param("bizType") String bizType,
                                       @Param("bizId") Long bizId);
}
