package com.fssc.archive.auth.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 登录请求（照搬 BCP LoginRequest，去 portalType）。 */
@Data
public class LoginRequest {
    @NotBlank(message = "用户名不能为空")
    private String username;
    @NotBlank(message = "密码不能为空")
    private String password;
    /** 验证码 ID（GET /api/auth/captcha 下发）。 */
    private String captchaId;
    /** 验证码输入。 */
    private String captchaCode;
}
