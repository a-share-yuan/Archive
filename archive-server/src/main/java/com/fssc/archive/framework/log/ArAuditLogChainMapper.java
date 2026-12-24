package com.fssc.archive.framework.log;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

@org.apache.ibatis.annotations.Mapper
public interface ArAuditLogChainMapper extends BaseMapper<ArAuditLogChain> {

    @Insert("""
            INSERT IGNORE INTO ar_audit_log_chain
            (tenant_id, chain_seq, event_type, hash_algorithm, username, module, oper_type, target, description,
             ip, success, error_message, prev_hash, row_hash, signature, create_time)
            VALUES (#{tenantId}, 0, 'GENESIS', #{hashAlgorithm}, 'SYSTEM', 'SYSTEM', 'GENESIS', NULL, NULL,
             NULL, 1, NULL, #{prevHash}, #{rowHash}, #{signature}, #{createTime})
            """)
    int insertGenesisMysql(@Param("tenantId") Long tenantId,
                           @Param("hashAlgorithm") String hashAlgorithm,
                           @Param("prevHash") String prevHash,
                           @Param("rowHash") String rowHash,
                           @Param("signature") String signature,
                           @Param("createTime") java.time.LocalDateTime createTime);

    @Insert("""
            MERGE INTO ar_audit_log_chain target
            USING DUAL ON (target.tenant_id = #{tenantId} AND target.chain_seq = 0)
            WHEN NOT MATCHED THEN INSERT
            (tenant_id, chain_seq, event_type, hash_algorithm, username, module, oper_type, target, description,
             ip, success, error_message, prev_hash, row_hash, signature, create_time)
            VALUES (#{tenantId}, 0, 'GENESIS', #{hashAlgorithm}, 'SYSTEM', 'SYSTEM', 'GENESIS', NULL, NULL,
             NULL, 1, NULL, #{prevHash}, #{rowHash}, #{signature}, #{createTime})
            """)
    int insertGenesisDm(@Param("tenantId") Long tenantId,
                        @Param("hashAlgorithm") String hashAlgorithm,
                        @Param("prevHash") String prevHash,
                        @Param("rowHash") String rowHash,
                        @Param("signature") String signature,
                        @Param("createTime") java.time.LocalDateTime createTime);

    @Insert("""
            INSERT INTO ar_audit_log_chain
            (tenant_id, chain_seq, event_type, hash_algorithm, username, module, oper_type, target, description,
             ip, success, error_message, prev_hash, row_hash, signature, create_time)
            VALUES (#{tenantId}, 0, 'GENESIS', #{hashAlgorithm}, 'SYSTEM', 'SYSTEM', 'GENESIS', NULL, NULL,
             NULL, 1, NULL, #{prevHash}, #{rowHash}, #{signature}, #{createTime})
            ON CONFLICT (tenant_id, chain_seq) DO NOTHING
            """)
    int insertGenesisKingbase(@Param("tenantId") Long tenantId,
                              @Param("hashAlgorithm") String hashAlgorithm,
                              @Param("prevHash") String prevHash,
                              @Param("rowHash") String rowHash,
                              @Param("signature") String signature,
                              @Param("createTime") java.time.LocalDateTime createTime);

    @Insert("""
            INSERT INTO ar_audit_log_chain
            (tenant_id, chain_seq, event_type, hash_algorithm, username, module, oper_type, target, description,
             ip, success, error_message, prev_hash, row_hash, signature, create_time)
            VALUES (#{row.tenantId}, #{row.chainSeq}, #{row.eventType}, #{row.hashAlgorithm}, #{row.username},
             #{row.module}, #{row.operType}, #{row.target}, #{row.description}, #{row.ip}, #{row.success},
             #{row.errorMessage}, #{row.prevHash}, #{row.rowHash}, #{row.signature}, #{row.createTime})
            """)
    int insertRow(@Param("row") ArAuditLogChain row);

    @Select("SELECT * FROM ar_audit_log_chain WHERE tenant_id = #{tenantId} AND chain_seq = 0 FOR UPDATE")
    ArAuditLogChain selectGenesisForUpdate(@Param("tenantId") Long tenantId);

    /**
     * 锁定读取当前链尾，供读提交隔离级别的数据库（DM、KingbaseES）使用。
     * 调用方事务可能早已建立快照，因此普通 SELECT 不可靠；FOR UPDATE 保证当前读。
     */
    @Select("""
            SELECT * FROM ar_audit_log_chain
            WHERE tenant_id = #{tenantId}
              AND chain_seq = (SELECT MAX(chain_seq) FROM ar_audit_log_chain WHERE tenant_id = #{tenantId})
            FOR UPDATE
            """)
    ArAuditLogChain selectLastForUpdate(@Param("tenantId") Long tenantId);

    /**
     * MySQL 专用：可重复读隔离级别下，WHERE 里的 MAX 子查询按事务快照做一致性读，
     * 即使外层 FOR UPDATE 也读不到其他事务刚提交的链尾，导致并发写入重复 chain_seq。
     * 因此改为不带子查询的倒序锁定读，走当前读获取最新链尾。
     */
    @Select("""
            SELECT * FROM ar_audit_log_chain
            WHERE tenant_id = #{tenantId}
            ORDER BY chain_seq DESC
            LIMIT 1
            FOR UPDATE
            """)
    ArAuditLogChain selectLastForUpdateMysql(@Param("tenantId") Long tenantId);

    @Select("SELECT * FROM ar_audit_log_chain WHERE tenant_id = #{tenantId} ORDER BY chain_seq ASC")
    List<ArAuditLogChain> selectChain(@Param("tenantId") Long tenantId);
}
