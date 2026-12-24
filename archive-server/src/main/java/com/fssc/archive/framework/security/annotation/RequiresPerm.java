package com.fssc.archive.framework.security.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 按钮/接口权限。value 为权限码，如 {@code exp:claim:submit}。
 * 最终权限 = 角色权限(perms) ∩ 套餐功能码(features)，见 PermissionAspect。
 *
 * <p>多码语义（OR）：支持一次声明多个权限码，持有其中任意一个即可通过，
 * 可用于兼容不同粒度或不同版本的权限码。</p>
 *
 * <p>单值写法 {@code @RequiresPerm("x")} 是 Java 数组单元素简写，语义与单元素数组一致。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPerm {
    String[] value();
}
