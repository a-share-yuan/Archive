package com.fssc.archive.auth;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

/** 口令 BCrypt 编解码（照搬 BCP PortalPasswordService）。 */
@Slf4j
@Component
public class ArchivePasswordService {
    private static final int STRENGTH = 10;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(STRENGTH);

    public boolean isEncoded(String stored) {
        if (stored == null || stored.length() != 60) return false;
        return stored.startsWith("$2a$") || stored.startsWith("$2b$") || stored.startsWith("$2y$");
    }

    public boolean isLegacyPlaintext(String stored) {
        return stored != null && !stored.isEmpty() && !isEncoded(stored);
    }

    public String encode(String raw) { return encoder.encode(raw); }

    public boolean matches(String raw, String stored) {
        if (raw == null || stored == null || !isEncoded(stored)) return false;
        try { return encoder.matches(raw, stored); }
        catch (IllegalArgumentException e) {
            log.warn("[档案认证] 口令密文格式异常: {}", e.getMessage());
            return false;
        }
    }
}
