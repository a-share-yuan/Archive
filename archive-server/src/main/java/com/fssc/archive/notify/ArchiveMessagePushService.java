package com.fssc.archive.notify;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.todo.entity.ArNotice;

import lombok.extern.slf4j.Slf4j;

/**
 * 站内信的外部消息推送（企业微信 / 钉钉 / 通用 Webhook）。
 *
 * <p>best-effort：推送失败只记录日志，不影响站内信落库。配置：
 * {@code archive.notify.webhook.enabled/url/type/timeout-seconds}。</p>
 */
@Slf4j
@Service
public class ArchiveMessagePushService {

    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final String url;
    private final String type;
    private final long timeoutSeconds;
    private final HttpClient client;

    public ArchiveMessagePushService(
            ObjectMapper objectMapper,
            @Value("${archive.notify.webhook.enabled:false}") boolean enabled,
            @Value("${archive.notify.webhook.url:}") String url,
            @Value("${archive.notify.webhook.type:generic}") String type,
            @Value("${archive.notify.webhook.timeout-seconds:5}") long timeoutSeconds) {
        this.objectMapper = objectMapper;
        this.enabled = enabled;
        this.url = url == null ? "" : url.trim();
        this.type = type == null ? "generic" : type.trim().toLowerCase();
        this.timeoutSeconds = Math.max(1, timeoutSeconds);
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(this.timeoutSeconds)).build();
    }

    /** 推送一条站内信；未启用/未配置 URL/发送失败返回 false，不抛异常。 */
    public boolean push(ArNotice notice) {
        if (!enabled || url.isBlank() || notice == null) {
            return false;
        }
        try {
            String body = payload(type, notice, objectMapper);
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return true;
            }
            log.warn("[消息推送] Webhook 返回 HTTP {}：{}", response.statusCode(),
                    response.body() == null ? "" : response.body().substring(0, Math.min(200, response.body().length())));
            return false;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.warn("[消息推送] Webhook 推送失败：{}", ex.getMessage());
            return false;
        }
    }

    /**
     * 构造推送报文。
     * <ul>
     *   <li>wecom：企业微信群机器人 text 报文；</li>
     *   <li>dingtalk：钉钉群机器人 text 报文；</li>
     *   <li>generic：{noticeType,title,content,archiveId,bizId,route,time} JSON。</li>
     * </ul>
     */
    public static String payload(String type, ArNotice notice, ObjectMapper mapper) throws Exception {
        String content = "【会计档案】" + (notice.getTitle() == null ? "" : notice.getTitle())
                + "\n" + (notice.getContent() == null ? "" : notice.getContent());
        Map<String, Object> body = new LinkedHashMap<>();
        if ("wecom".equalsIgnoreCase(type) || "dingtalk".equalsIgnoreCase(type)
                || "wechat".equalsIgnoreCase(type)) {
            body.put("msgtype", "text");
            body.put("text", Map.of("content", content));
        } else {
            body.put("noticeType", notice.getNoticeType());
            body.put("title", notice.getTitle());
            body.put("content", notice.getContent());
            body.put("archiveId", notice.getArchiveId());
            body.put("bizId", notice.getBizId());
            body.put("route", notice.getRoute());
            body.put("time", notice.getCreateTime());
        }
        return mapper.writeValueAsString(body);
    }
}
