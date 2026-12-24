package com.fssc.archive.openapi;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 外部凭证开放 API 配置。
 *
 * <p>供其它业务系统（报销 / 应付 / 财务共享 / 审计门户）按<b>凭证号</b>调用档案，
 * 无需先登录档案系统。鉴权走 HMAC-SHA256 签名，签名原文：
 * <pre>
 *   &lt;ts&gt;.&lt;tenantId&gt;.&lt;voucherNo&gt;
 * </pre>
 * 与入站推送通道（{@code ar_inbound_channel}）刻意分开：那是"推数据进来"，
 * 这是"按凭证查档出去"，调用方与密钥分发范围不同，不能共用一把密钥。
 */
@Component
@ConfigurationProperties(prefix = "archive.open-api")
public class OpenApiProperties {

    /**
     * 共享密钥（>= 32 字节）。未配置时所有 /api/open/** 端点 fail-closed。
     * 生产由环境变量 ARCHIVE_OPEN_API_SECRET 注入。
     */
    private String secret = "";

    /** 签名有效时间窗（秒），默认 5 分钟。 */
    private long timestampToleranceSeconds = 300;

    /** view 端点跳转的前端地址（含协议与端口），默认本机 8097。 */
    private String frontendBaseUrl = "http://127.0.0.1:8097";

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public long getTimestampToleranceSeconds() {
        return timestampToleranceSeconds;
    }

    public void setTimestampToleranceSeconds(long timestampToleranceSeconds) {
        this.timestampToleranceSeconds = timestampToleranceSeconds;
    }

    public String getFrontendBaseUrl() {
        return frontendBaseUrl;
    }

    public void setFrontendBaseUrl(String frontendBaseUrl) {
        this.frontendBaseUrl = frontendBaseUrl;
    }
}
