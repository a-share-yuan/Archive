package com.fssc.archive.auth;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import lombok.Getter;

/**
 * 登录图形验证码（照搬 BCP CaptchaService）。
 *
 * <p>纯 JDK java.awt 绘图，无三方依赖；校验码内存一次性缓存 TTL 120s，
 * 取用即删（无论对错），缓解撞码。</p>
 */
@Service
public class ArchiveCaptchaService {
    private static final long TTL = 120_000L;
    private static final int W = 120, H = 40, LEN = 4;
    private static final char[] CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private final Map<String, Entry> store = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    @Value("${archive.auth.captcha.debug-text:false}")
    private boolean debugText;

    public GeneratedCaptcha generate() {
        purge();
        String id = UUID.randomUUID().toString().replace("-", "");
        StringBuilder sb = new StringBuilder(LEN);
        for (int i = 0; i < LEN; i++) sb.append(CHARS[random.nextInt(CHARS.length)]);
        String code = sb.toString();
        store.put(id, new Entry(code, System.currentTimeMillis() + TTL));
        return new GeneratedCaptcha(id, render(code), debugText ? code : null);
    }

    /** 校验并立即失效。 */
    public boolean validate(String id, String code) {
        if (id == null || code == null) return false;
        Entry e = store.remove(id);
        if (e == null || System.currentTimeMillis() > e.expiresAt) return false;
        return e.code.equalsIgnoreCase(code.trim());
    }

    private String render(String code) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(245, 247, 250));
            g.fillRect(0, 0, W, H);
            g.setFont(new Font("SansSerif", Font.BOLD, 26));
            g.setColor(new Color(200, 205, 215));
            for (int i = 0; i < 5; i++) g.drawLine(random.nextInt(W), random.nextInt(H),
                    random.nextInt(W), random.nextInt(H));
            for (int i = 0; i < 50; i++) g.fillRect(random.nextInt(W), random.nextInt(H), 1, 1);
            for (int i = 0; i < code.length(); i++) {
                g.setColor(new Color(random.nextInt(80), random.nextInt(90), random.nextInt(120)));
                g.drawString(String.valueOf(code.charAt(i)), 16 + i * 24, 28 + random.nextInt(6));
            }
        } finally { g.dispose(); }
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bos);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (Exception e) { throw new IllegalStateException("验证码渲染失败", e); }
    }

    private void purge() {
        long now = System.currentTimeMillis();
        store.entrySet().removeIf(en -> en.getValue().expiresAt <= now);
    }

    @Getter
    public static class GeneratedCaptcha {
        private final String captchaId;
        private final String imageDataUrl;
        private final String debugCode;
        GeneratedCaptcha(String id, String img, String debug) {
            this.captchaId = id; this.imageDataUrl = img; this.debugCode = debug;
        }
    }
    private static final class Entry {
        final String code; final long expiresAt;
        Entry(String c, long e) { this.code = c; this.expiresAt = e; }
    }
}
