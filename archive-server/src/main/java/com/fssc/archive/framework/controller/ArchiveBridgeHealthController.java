package com.fssc.archive.framework.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.integration.ArchiveBridgeSigner;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 会计系统桥接自检控制器（免鉴权）。
 *
 * <p><b>用途</b>：部署后确认"档案系统 → 会计系统"通道是否真正打通。
 * 两侧密钥不一致是最常见的部署故障（环境变量没注入 / 注入错了值），
 * 表现为所有档案取数都静默降级为空 —— 排查很费时间。本端点做<b>一次真实的签名往返</b>并汇报结果，
 * 不返回任何业务数据。</p>
 *
 * <p><b>为什么不用 {@code AccountingSystemPort} 探测</b>：契约层的方法都被
 * {@code call(...)} 包着，失败时只记 warn 并返回 null —— 探测会永远报"OK"。
 * 此处直接发起一次带签名的 HTTP 调用，让异常真实冒出来。</p>
 *
 * <p>路径在认证过滤器白名单内，但只暴露通道状态，不暴露数据。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/health/bridge")
@RequiredArgsConstructor
public class ArchiveBridgeHealthController {

    private final ArchiveBridgeSigner signer;

    /** 桥接共享密钥（仅判断是否已配置，不返回内容）。 */
    @Value("${archive.integration.secret:}")
    private String secret;

    /** 会计系统地址。 */
    @Value("${archive.integration.base-url:}")
    private String baseUrl;

    /** 集成模式：http | stub。 */
    @Value("${archive.integration.mode:stub}")
    private String mode;

    /** 自检使用的租户 ID（探测需要真实租户上下文，故显式配置）。 */
    @Value("${archive.integration.probe-tenant-id:1}")
    private Long probeTenantId;

    /**
     * 桥接通道自检。
     *
     * @return 自检报告（配置项 + 往返结果）
     */
    @GetMapping
    public Result<Map<String, Object>> check() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", mode);
        out.put("secretConfigured", ArchiveBridgeSigner.hasSecret(secret));
        out.put("baseUrl", baseUrl);

        Map<String, Object> probe = new LinkedHashMap<>();
        if ("stub".equalsIgnoreCase(mode)) {
            probe.put("roundTrip", "SKIPPED");
            probe.put("detail", "当前为 stub 模式（未连真实会计系统），把 archive.integration.mode 改为 http 后再测");
        } else if (!ArchiveBridgeSigner.hasSecret(secret)) {
            probe.put("roundTrip", "SKIPPED");
            probe.put("detail", "共享密钥未配置或强度不足（archive.integration.secret），已 fail-closed，不会发出无签名请求");
        } else {
            doProbe(probe);
        }
        out.put("probe", probe);
        boolean up = "stub".equalsIgnoreCase(mode) || "OK".equals(probe.get("roundTrip"));
        out.put("status", up ? "UP" : "DOWN");
        return Result.success(out);
    }

    /**
     * 发起一次带签名的 ping 调用。
     *
     * <p>ping 端点只回显租户与时间戳，不返回任何业务数据。</p>
     */
    private void doProbe(Map<String, Object> probe) {
        String path = "/api/archive-bridge/ping";
        try {
            long ts = System.currentTimeMillis() / 1000;
            String sig = signer.sign(secret, ts, probeTenantId, "GET", path, "");
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(baseUrl + path))
                    .header(ArchiveBridgeSigner.HEADER_TENANT, String.valueOf(probeTenantId))
                    .header(ArchiveBridgeSigner.HEADER_TIMESTAMP, String.valueOf(ts))
                    .header(ArchiveBridgeSigner.HEADER_SIGNATURE, sig)
                    .timeout(java.time.Duration.ofSeconds(10))
                    .GET()
                    .build();
            java.net.http.HttpResponse<String> resp = client.send(req,
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                probe.put("roundTrip", "OK");
                probe.put("detail", resp.body());
            } else {
                probe.put("roundTrip", "FAILED");
                probe.put("detail", "会计系统返回 HTTP " + resp.statusCode() + "：" + trim(resp.body()));
            }
        } catch (Exception ex) {
            probe.put("roundTrip", "FAILED");
            probe.put("detail", ex.getMessage());
            log.warn("[桥接自检] 往返失败: {}", ex.getMessage());
        }
    }

    /** 截断响应体，避免自检报告过长。 */
    private static String trim(String s) {
        if (s == null) {
            return "";
        }
        return s.length() <= 200 ? s : s.substring(0, 200) + "...";
    }
}
