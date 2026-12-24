package com.fssc.archive.auth;

import java.util.List;
import org.springframework.stereotype.Service;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fssc.archive.auth.entity.SysSecurityConfig;
import com.fssc.archive.auth.mapper.SysSecurityConfigMapper;
import lombok.RequiredArgsConstructor;

/** 安全策略配置服务（照搬 BCP SecurityConfigService，热生效）。 */
@Service
@RequiredArgsConstructor
public class SecurityConfigService {
    public static final String KEY_PWD_MIN = "pwd.min.length";
    public static final String KEY_PWD_MAX = "pwd.max.length";
    public static final String KEY_PWD_COMPLEX = "pwd.complexity";
    public static final String KEY_PWD_HISTORY = "pwd.history.count";
    public static final String KEY_PWD_EXPIRE = "pwd.expire.days";
    public static final String KEY_PWD_REMIND = "pwd.remind.days";
    public static final String KEY_LOCK_THRESHOLD = "pwd.lock.threshold";
    public static final String KEY_LOCK_MINUTES = "pwd.lock.minutes";
    public static final String KEY_CAPTCHA = "auth.captcha.enabled";
    public static final String KEY_SESSION_MAX = "session.max";
    public static final String KEY_SESSION_STRATEGY = "session.strategy";

    private final SysSecurityConfigMapper mapper;

    public String get(String key, String def) {
        SysSecurityConfig row = mapper.selectOne(Wrappers.<SysSecurityConfig>lambdaQuery()
                .eq(SysSecurityConfig::getConfigKey, key));
        return row == null ? def : row.getConfigValue();
    }

    public int getInt(String key, int def) {
        try { return Integer.parseInt(get(key, String.valueOf(def))); }
        catch (NumberFormatException e) { return def; }
    }

    public boolean getBool(String key, boolean def) {
        return Boolean.parseBoolean(get(key, String.valueOf(def)));
    }

    public List<SysSecurityConfig> listAll() {
        return mapper.selectList(Wrappers.<SysSecurityConfig>lambdaQuery());
    }
}
