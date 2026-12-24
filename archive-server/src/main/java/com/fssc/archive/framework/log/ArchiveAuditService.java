package com.fssc.archive.framework.log;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.framework.crypto.ArchiveCryptoService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;

@Service
public class ArchiveAuditService {
    private static final String ZERO_HASH = "0".repeat(64);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");

    private final ArAuditLogChainMapper mapper;
    private final ArchiveDatabaseDialect database;
    private final String secret;
    private final ArchiveCryptoService crypto;

    public ArchiveAuditService(ArAuditLogChainMapper mapper,
                               ArchiveDatabaseDialect database,
                               @Value("${archive.audit.hmac-secret:}") String secret,
                               ArchiveCryptoService crypto) {
        this.mapper = mapper;
        this.database = database;
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("ARCHIVE_AUDIT_HMAC_SECRET 至少需要 32 字节");
        }
        this.secret = secret;
        this.crypto = crypto;
    }

    @Transactional(rollbackFor = Exception.class)
    public ArAuditLogChain record(String username, String module, String operType, String target,
                                  String description, String ip, boolean success, String errorMessage) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new BizException(ErrorCode.TENANT_CONTEXT_MISSING, "操作审计缺少租户上下文");
        }
        LocalDateTime now = micros(LocalDateTime.now());
        String algorithm = crypto.writesSm3() ? ArchiveCryptoService.SM3 : ArchiveCryptoService.SHA256;
        // 先取创世锚点的排他锁再按需补插：MySQL 可重复读下 INSERT IGNORE 命中重复键会先对
        // 该行加共享锁，两个并发事务再同时升级排他锁就会死锁（实网已复现）。
        ArAuditLogChain genesis = mapper.selectGenesisForUpdate(tenantId);
        if (genesis == null) {
            ArAuditLogChain genesisTemplate = genesis(tenantId, now);
            genesisTemplate.setHashAlgorithm(algorithm);
            String genesisHash = hash(ZERO_HASH, canonical(genesisTemplate), algorithm);
            insertGenesis(tenantId, algorithm, ZERO_HASH, genesisHash, sign(genesisHash, algorithm), now);
            genesis = mapper.selectGenesisForUpdate(tenantId);
            if (genesis == null) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "操作审计创世锚点不存在");
            }
        }
        ArAuditLogChain last = database.isMysql()
                ? mapper.selectLastForUpdateMysql(tenantId)
                : mapper.selectLastForUpdate(tenantId);
        String prevHash = last == null ? genesis.getRowHash() : last.getRowHash();
        long sequence = last == null ? 1 : last.getChainSeq() + 1;

        ArAuditLogChain row = new ArAuditLogChain();
        row.setTenantId(tenantId);
        row.setChainSeq(sequence);
        row.setEventType("OPERATION");
        row.setHashAlgorithm(algorithm);
        row.setUsername(trim(username, 64, "anonymous"));
        row.setModule(trim(module, 64, "UNKNOWN"));
        row.setOperType(trim(operType, 32, "OTHER"));
        row.setTarget(trim(target, 512, null));
        row.setDescription(trim(description, 1024, null));
        row.setIp(trim(ip, 64, null));
        row.setSuccess(success);
        row.setErrorMessage(trim(errorMessage, 1024, null));
        row.setPrevHash(prevHash);
        row.setCreateTime(now);
        row.setRowHash(hash(prevHash, canonical(row), algorithm));
        row.setSignature(sign(row.getRowHash(), algorithm));
        mapper.insertRow(row);
        return row;
    }

    private void insertGenesis(Long tenantId, String algorithm, String prevHash, String rowHash,
                               String signature, LocalDateTime createTime) {
        if (database.isMysql()) {
            mapper.insertGenesisMysql(tenantId, algorithm, prevHash, rowHash, signature, createTime);
        } else if (database.isDm()) {
            mapper.insertGenesisDm(tenantId, algorithm, prevHash, rowHash, signature, createTime);
        } else if (database.isKingbase()) {
            mapper.insertGenesisKingbase(tenantId, algorithm, prevHash, rowHash, signature, createTime);
        } else {
            throw new IllegalStateException("审计链暂不支持数据库方言: " + database.dbType());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ArAuditLogChain recordFailure(String username, String module, String operType, String target,
                                         String description, String ip, String errorMessage) {
        return record(username, module, operType, target, description, ip, false, errorMessage);
    }

    public IPage<ArAuditLogChain> page(int page, int size, String username, String module, String result) {
        long pageNumber = Math.max(1L, page);
        long pageSize = Math.min(200L, Math.max(1L, size));
        Page<ArAuditLogChain> p = new Page<>(pageNumber, pageSize);
        mapper.selectPage(p, Wrappers.<ArAuditLogChain>lambdaQuery()
                .eq(ArAuditLogChain::getTenantId, TenantContext.getTenantId())
                .eq(ArAuditLogChain::getEventType, "OPERATION")
                .like(username != null && !username.isBlank(), ArAuditLogChain::getUsername, username)
                .like(module != null && !module.isBlank(), ArAuditLogChain::getModule, module)
                .eq(result != null && !result.isBlank(), ArAuditLogChain::getSuccess, "SUCCESS".equals(result))
                .orderByDesc(ArAuditLogChain::getChainSeq));
        return p;
    }

    public Map<String, Object> verify() {
        Long tenantId = TenantContext.getTenantId();
        List<ArAuditLogChain> rows = mapper.selectChain(tenantId);
        List<String> issues = new ArrayList<>();
        long expected = 0;
        String previousHash = ZERO_HASH;
        for (ArAuditLogChain row : rows) {
            String location = "序号 " + row.getChainSeq();
            if (row.getChainSeq() == null || row.getChainSeq() != expected) {
                issues.add(location + "：链序号不连续或缺失");
            }
            if (expected == 0 && (row.getEventType() == null || !"GENESIS".equals(row.getEventType()))) {
                issues.add(location + "：创世锚点类型异常");
            }
            if (expected > 0 && (row.getEventType() == null || !"OPERATION".equals(row.getEventType()))) {
                issues.add(location + "：操作事件类型异常");
            }
            if (!hex(row.getPrevHash()).equals(previousHash)) {
                issues.add(location + "：前序哈希不匹配");
            }
            String algorithm = algorithm(row);
            if (algorithm == null) {
                issues.add(location + "：不支持的哈希算法");
            } else {
                String calculated = hash(previousHash, canonical(row), algorithm);
                if (!hex(row.getRowHash()).equals(calculated)) {
                    issues.add(location + "：行哈希不匹配");
                }
                if (!constantHexEquals(row.getSignature(), sign(calculated, algorithm))) {
                    issues.add(location + "：数字签名不匹配");
                }
            }
            previousHash = hex(row.getRowHash());
            expected++;
        }
        if (rows.isEmpty()) {
            issues.add("当前租户尚无审计链");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("valid", issues.isEmpty());
        result.put("checkedRows", rows.size());
        result.put("operationCount", Math.max(0, rows.size() - 1));
        result.put("lastSeq", rows.isEmpty() ? 0 : rows.get(rows.size() - 1).getChainSeq());
        result.put("lastHash", rows.isEmpty() ? ZERO_HASH : previousHash);
        result.put("issues", issues);
        return result;
    }

    private static ArAuditLogChain genesis(Long tenantId, LocalDateTime createTime) {
        ArAuditLogChain row = new ArAuditLogChain();
        row.setTenantId(tenantId);
        row.setChainSeq(0L);
        row.setEventType("GENESIS");
        row.setUsername("SYSTEM");
        row.setModule("SYSTEM");
        row.setOperType("GENESIS");
        row.setSuccess(true);
        row.setCreateTime(createTime);
        return row;
    }

    private String hash(String previousHash, String payload, String algorithm) {
        byte[] input = (previousHash + "\0" + payload).getBytes(StandardCharsets.UTF_8);
        return crypto.digestHex(algorithm, input);
    }

    private String sign(String rowHash, String algorithm) {
        return crypto.hmacHex(algorithm, secret, rowHash);
    }

    private static String algorithm(ArAuditLogChain row) {
        String value = row.getHashAlgorithm();
        if (value == null || value.isBlank()) {
            return ArchiveCryptoService.SHA256;
        }
        return ArchiveCryptoService.SHA256.equals(value) || ArchiveCryptoService.SM3.equals(value) ? value : null;
    }

    private static String canonical(ArAuditLogChain row) {
        StringBuilder out = new StringBuilder();
        append(out, row.getTenantId());
        append(out, row.getChainSeq());
        append(out, row.getEventType());
        append(out, row.getUsername());
        append(out, row.getModule());
        append(out, row.getOperType());
        append(out, row.getTarget());
        append(out, row.getDescription());
        append(out, row.getIp());
        append(out, row.getSuccess());
        append(out, row.getErrorMessage());
        append(out, row.getCreateTime() == null ? null : TIME_FORMAT.format(row.getCreateTime()));
        if (ArchiveCryptoService.SM3.equals(row.getHashAlgorithm())) {
            append(out, ArchiveCryptoService.SM3);
        }
        return out.toString();
    }

    private static void append(StringBuilder out, Object value) {
        if (value == null) {
            out.append("-1:");
            return;
        }
        String text = value.toString();
        out.append(text.length()).append(':').append(text);
    }

    private static boolean constantHexEquals(String left, String right) {
        if (left == null || right == null) return false;
        return MessageDigest.isEqual(left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    private static String hex(String value) {
        return value == null ? "" : value;
    }

    private static LocalDateTime micros(LocalDateTime value) {
        return value.withNano((value.getNano() / 1000) * 1000);
    }

    private static String trim(String value, int max, String fallback) {
        String text = value == null ? fallback : value.trim();
        if (text == null) return null;
        return text.length() <= max ? text : text.substring(0, max);
    }
}
