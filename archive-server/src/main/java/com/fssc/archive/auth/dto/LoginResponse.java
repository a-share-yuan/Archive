package com.fssc.archive.auth.dto;

import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Data;

/** 登录响应（照搬 BCP LoginResponse，去 portal config）。 */
@Data
@AllArgsConstructor
public class LoginResponse {
    private String token;
    private UserInfo user;

    @Data
    @AllArgsConstructor
    public static class UserInfo {
        private Long userId;
        private String username;
        private String realName;
        private Long tenantId;
        private Long companyId;
        /** 用户密级（PUBLIC/INTERNAL/CONFIDENTIAL/SECRET），空值按 INTERNAL 下发 */
        private String securityLevel;
        private List<String> roles;
        private List<String> menus;
        private List<String> perms;
        private Map<String, Object> pwdSecurity;
    }
}
