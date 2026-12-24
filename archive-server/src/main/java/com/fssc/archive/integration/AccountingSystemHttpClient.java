package com.fssc.archive.integration;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 会计系统 HTTP 适配器（生产实现）。
 *
 * <p>把 {@link AccountingSystemPort} 的调用转成对会计系统 {@code /api/archive-bridge/**} 的请求。</p>
 *
 * <h3>签名</h3>
 * 每次调用都带三个头：{@code X-Archive-Tenant} / {@code X-Archive-Timestamp} / {@code X-Archive-Signature}。
 * 签名原文 = {@code <ts>.<tenantId>.<method>.<path>.<body>}，租户/方法/路径全部入签名，
 * 故请求头无法被篡改（详见 {@link ArchiveBridgeSigner}）。
 *
 * <p><b>body 必须先序列化成字符串再签、再原样发出</b>：会计系统侧验签取的是请求体原文，
 * 若这里签的是序列化前对象、发出的是序列化后字节，两侧原文就不一致，验签必然失败。</p>
 *
 * <h3>降级策略</h3>
 * 任一调用失败时<b>不抛异常打断档案主流程</b>，只记 warn 并返回空值——
 * 避免会计系统瞬时不可用导致档案主流程整体停摆。
 * 但<b>流程发起失败必须冒泡</b>，否则会留下无流程的孤儿单。
 */
@Component
@ConditionalOnProperty(prefix = "archive.integration", name = "mode", havingValue = "http", matchIfMissing = true)
public class AccountingSystemHttpClient implements AccountingSystemPort {

    private static final Logger log = LoggerFactory.getLogger(AccountingSystemHttpClient.class);

    private final RestClient client;
    private final String baseUrl;
    private final String secret;
    private final ArchiveBridgeSigner signer;
    private final ObjectMapper objectMapper;

    public AccountingSystemHttpClient(RestClient.Builder builder,
                                      Environment env,
                                      ArchiveBridgeSigner signer,
                                      ObjectMapper objectMapper) {
        this.baseUrl = env.getProperty("archive.integration.base-url", "http://127.0.0.1:8089");
        this.secret = env.getProperty("archive.integration.secret", "");
        this.signer = signer;
        this.objectMapper = objectMapper;
        this.client = builder.baseUrl(this.baseUrl).build();
    }

    // ==================== 凭证 ====================

    @Override
    public VoucherBrief findVoucherByNo(Long tenantId, String voucherNo) {
        String path = "/api/archive-bridge/voucher/by-no?voucherNo=" + enc(voucherNo);
        return call("查询凭证 " + voucherNo,
                () -> get(tenantId, path, VoucherBrief.class));
    }

    @Override
    public VoucherBrief findVoucherById(Long tenantId, Long voucherId) {
        String path = "/api/archive-bridge/voucher/" + voucherId;
        return call("查询凭证 " + voucherId,
                () -> get(tenantId, path, VoucherBrief.class));
    }

    @Override
    public List<SourceAttachment> listVoucherAttachments(Long tenantId, Long voucherId) {
        String path = "/api/archive-bridge/voucher/" + voucherId + "/attachments";
        List<SourceAttachment> list = call("查询凭证附件 " + voucherId,
                () -> get(tenantId, path, new ParameterizedTypeReference<List<SourceAttachment>>() {}));
        return list == null ? List.of() : list;
    }

    @Override
    public List<SourceAttachment> listBillAttachments(Long tenantId, Long billId) {
        String path = "/api/archive-bridge/bill/" + billId + "/attachments";
        List<SourceAttachment> list = call("查询单据附件 " + billId,
                () -> get(tenantId, path, new ParameterizedTypeReference<List<SourceAttachment>>() {}));
        return list == null ? List.of() : list;
    }

    // ==================== 用户与角色 ====================

    @Override
    public String resolveUserName(Long tenantId, Long userId) {
        String path = "/api/archive-bridge/user/" + userId + "/name";
        return call("查询用户 " + userId,
                () -> get(tenantId, path, String.class));
    }

    @Override
    public List<Long> listUserIdsByRole(Long tenantId, String roleCode) {
        String path = "/api/archive-bridge/role/" + enc(roleCode) + "/users";
        List<Long> list = call("查询角色用户 " + roleCode,
                () -> get(tenantId, path, new ParameterizedTypeReference<List<Long>>() {}));
        return list == null ? List.of() : list;
    }

    // ==================== 文件 ====================

    @Override
    public Map<Long, String> getFileDigests(Long tenantId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> map = call("查询文件摘要",
                () -> post(tenantId, "/api/archive-bridge/file/digests", fileIds,
                        new ParameterizedTypeReference<Map<Long, String>>() {}));
        return map == null ? Collections.emptyMap() : map;
    }

    @Override
    public List<com.fssc.archive.integration.model.SysFile> listFiles(Long tenantId, List<Long> fileIds) {
        if (fileIds == null || fileIds.isEmpty()) {
            return List.of();
        }
        List<com.fssc.archive.integration.model.SysFile> list = call("查文件元数据",
                () -> post(tenantId, "/api/archive-bridge/file/list", fileIds,
                        new ParameterizedTypeReference<List<com.fssc.archive.integration.model.SysFile>>() {}));
        return list == null ? List.of() : list;
    }

    @Override
    public String createDownloadToken(Long tenantId, Long fileId) {
        String path = "/api/archive-bridge/file/" + fileId + "/token";
        return call("取下载令牌 " + fileId,
                () -> post(tenantId, path, null, String.class));
    }

    @Override
    public SourceAttachment moveFileToArchive(Long tenantId, Long fileId) {
        String path = "/api/archive-bridge/file/" + fileId + "/move-to-archive";
        return call("迁移文件到档案区 " + fileId,
                () -> post(tenantId, path, null, SourceAttachment.class));
    }

    /**
     * 下载文件本体。会计系统桥接 {@code GET /file/{id}/download} 返回裸二进制，
     * 文件名与类型放响应头 {@code X-File-Name} / {@code Content-Type}。
     * 失败降级为 null（取证包据此标注该件本体缺失，不静默当成功）。
     */
    @Override
    public FileBytes downloadFile(Long tenantId, Long fileId) {
        if (fileId == null) {
            return null;
        }
        return call("下载文件本体 " + fileId, () -> {
            String path = "/api/archive-bridge/file/" + fileId + "/download";
            Map<String, String> headers = signHeaders(tenantId, "GET", path, "");
            org.springframework.http.ResponseEntity<byte[]> resp = client.get()
                    .uri(java.net.URI.create(baseUrl + path))
                    .headers(h -> headers.forEach(h::set))
                    .retrieve().toEntity(byte[].class);
            byte[] body = resp.getBody();
            if (body == null || body.length == 0) {
                return null;
            }
            String name = resp.getHeaders().getFirst("X-File-Name");
            if (name != null && !name.isBlank()) {
                try {
                    name = java.net.URLDecoder.decode(name, java.nio.charset.StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                    // 非编码文件名保持原样
                }
            }
            if (name == null || name.isBlank()) {
                name = "file-" + fileId;
            }
            String type = resp.getHeaders().getContentType() == null
                    ? "application/octet-stream" : resp.getHeaders().getContentType().toString();
            return new FileBytes(body, name, type);
        });
    }

    // ==================== 公司与编号 ====================

    @Override
    public boolean isNonCentralArchive(Long tenantId, Long companyId) {
        String path = "/api/archive-bridge/company/" + companyId + "/archive-mode";
        Boolean r = call("查询归档模式 " + companyId,
                () -> get(tenantId, path, Boolean.class));
        return Boolean.TRUE.equals(r);
    }

    @Override
    public String nextNumber(Long tenantId, String ruleCode) {
        String path = "/api/archive-bridge/number/" + enc(ruleCode);
        String no = call("取编号 " + ruleCode,
                () -> post(tenantId, path, null, String.class));
        if (no == null || no.isBlank()) {
            throw new IllegalStateException("编号规则 " + ruleCode + " 取号失败：会计系统返回空");
        }
        return no;
    }

    // ==================== 流程 ====================

    @Override
    public String startFlow(Long tenantId, String bizType, Long bizId, Long userId, String title) {
        // 流程发起失败必须冒泡：静默降级会留下没有流程的孤儿单
        String path = "/api/archive-bridge/flow/start";
        String procInstId = post(tenantId, path, new FlowStart(bizType, bizId, userId, title), String.class);
        if (procInstId == null || procInstId.isBlank()) {
            throw new IllegalStateException("流程 " + bizType + " 发起失败：会计系统返回空");
        }
        return procInstId;
    }

    @Override
    public boolean hasActiveTask(Long tenantId, String bizType, Long bizId) {
        String path = "/api/archive-bridge/flow/active?bizType=" + enc(bizType) + "&bizId=" + bizId;
        Boolean r = call("查在途流程 " + bizType + "/" + bizId,
                () -> get(tenantId, path, Boolean.class));
        return Boolean.TRUE.equals(r);
    }

    @Override
    public Map<Long, String> findArchiveFlowKeys(Long tenantId, String bizType, List<Long> archiveIds) {
        if (archiveIds == null || archiveIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> map = call("查归档流实例",
                () -> post(tenantId, "/api/archive-bridge/flow/keys", new FlowKeys(bizType, archiveIds),
                        new ParameterizedTypeReference<Map<Long, String>>() {}));
        return map == null ? Collections.emptyMap() : map;
    }

    // ==================== 审计与单据 ====================

    @Override
    public void recordAudit(Long tenantId, String bizType, Long bizId, String bizNo,
                            String objType, String objId, String action,
                            String beforeJson, String afterJson, String remark) {
        String path = "/api/archive-bridge/audit";
        call("记审计 " + bizType + "/" + bizId,
                () -> post(tenantId, path,
                        new AuditPayload(bizType, bizId, bizNo, objType, objId, action, beforeJson, afterJson, remark),
                        String.class));
    }

    @Override
    public List<PendingBill> listPendingArchiveBills(Long tenantId, Long companyId, int limit) {
        String path = "/api/archive-bridge/bill/pending?companyId="
                + (companyId == null ? "" : companyId) + "&limit=" + limit;
        List<PendingBill> list = call("查待归档单据",
                () -> get(tenantId, path, new ParameterizedTypeReference<List<PendingBill>>() {}));
        return list == null ? List.of() : list;
    }

    @Override
    public BillSnapshot findBillForArchive(Long tenantId, Long billId) {
        String path = "/api/archive-bridge/bill/" + billId;
        return call("查单据快照 " + billId,
                () -> get(tenantId, path, BillSnapshot.class));
    }

    @Override
    public void markBillArchived(Long tenantId, Long billId) {
        String path = "/api/archive-bridge/bill/" + billId + "/mark-archived";
        call("回写已归档 " + billId,
                () -> post(tenantId, path, null, String.class));
    }

    @Override
    public void notify(Long tenantId, List<Long> toUserIds, String title, String content) {
        String path = "/api/archive-bridge/notify";
        call("发通知 " + title,
                () -> post(tenantId, path, new NotifyPayload(toUserIds, title, content), String.class));
    }

    // ==================== 传输层 ====================

    /**
     * GET 请求（body 为空串）。
     */
    private <T> T get(Long tenantId, String path, Class<T> type) {
        return exchange(tenantId, "GET", path, null, type);
    }

    /**
     * GET 请求（泛型集合）。
     */
    private <T> T get(Long tenantId, String path, ParameterizedTypeReference<T> type) {
        return exchange(tenantId, "GET", path, null, type);
    }

    /**
     * POST 请求。{@code payload} 为 null 时发空 body（签名原文为空串）。
     */
    private <T> T post(Long tenantId, String path, Object payload, Class<T> type) {
        return exchange(tenantId, "POST", path, payload, type);
    }

    /**
     * POST 请求（泛型集合）。
     */
    private <T> T post(Long tenantId, String path, Object payload, ParameterizedTypeReference<T> type) {
        return exchange(tenantId, "POST", path, payload, type);
    }

    /**
     * 统一出口：序列化 → 签名 → 发出 → 反序列化。
     *
     * <p><b>签名与发 body's 是同一份字符串</b>，这是验签能过的前提。</p>
     */
    private <T> T exchange(Long tenantId, String method, String path, Object payload, Class<T> type) {
        String body = payload == null ? "" : toJson(payload);
        Map<String, String> headers = signHeaders(tenantId, method, path, body);
        RestClient.RequestBodySpec spec = client.method(org.springframework.http.HttpMethod.valueOf(method))
                .uri(java.net.URI.create(baseUrl + path))
                .headers(h -> headers.forEach(h::set));
        if (!body.isEmpty()) {
            spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.retrieve().body(type);
    }

    /**
     * 统一出口（泛型集合）。
     */
    private <T> T exchange(Long tenantId, String method, String path, Object payload,
                           ParameterizedTypeReference<T> type) {
        String body = payload == null ? "" : toJson(payload);
        Map<String, String> headers = signHeaders(tenantId, method, path, body);
        RestClient.RequestBodySpec spec = client.method(org.springframework.http.HttpMethod.valueOf(method))
                .uri(java.net.URI.create(baseUrl + path))
                .headers(h -> headers.forEach(h::set));
        if (!body.isEmpty()) {
            spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        return spec.retrieve().body(type);
    }

    /**
     * 生成签名头。密钥未配置时 fail-closed：直接抛错，不发无签名的请求。
     */
    private Map<String, String> signHeaders(Long tenantId, String method, String path, String body) {
        if (!ArchiveBridgeSigner.hasSecret(secret)) {
            throw new IllegalStateException(
                    "档案桥接共享密钥未配置（archive.integration.secret）：拒绝向会计系统发起无签名请求");
        }
        return signer.headers(secret, tenantId, method, path, body);
    }

    /** 对象 → JSON 字符串。 */
    private String toJson(Object payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            throw new IllegalStateException("请求体序列化失败: " + e.getMessage(), e);
        }
    }

    /** 查询串编码。 */
    private static String enc(String raw) {
        if (raw == null) {
            return "";
        }
        return java.net.URLEncoder.encode(raw, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** 失败降级：只记 warn，不打断档案主流程。 */
    private <T> T call(String what, java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception ex) {
            log.warn("[会计系统集成] {} 失败：{}", what, ex.getMessage());
            return null;
        }
    }

    private record FlowStart(String bizType, Long bizId, Long userId, String title) {}
    private record FlowKeys(String bizType, List<Long> ids) {}
    private record AuditPayload(String bizType, Long bizId, String bizNo,
                                String objType, String objId, String action,
                                String beforeJson, String afterJson, String remark) {}
    private record NotifyPayload(List<Long> toUserIds, String title, String content) {}
}
