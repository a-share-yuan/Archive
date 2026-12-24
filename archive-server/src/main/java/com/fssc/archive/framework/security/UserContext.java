package com.fssc.archive.framework.security;

import java.util.function.Supplier;

import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;

/**
 * 当前登录用户上下文（线程级）。在 JwtAuthFilter 解析 Token 后写入，
 * 业务/切面通过它取权限码、功能码、数据权限范围。
 *
 * <p><b>系统任务模式</b>：定时任务/后台批处理线程没有登录用户，但要做“系统自己”的读写
 * （如定时归档建卷后追加卷内件）。若按匿名处理，密级闸门会把内部级档案判为不可读，
 * 任务会在写了一半的地方失败。系统任务用 {@link #runAsSystem(Runnable)} 显式声明身份，
 * 该标记只影响“后台任务算不算有权读”，不放宽任何 HTTP 入口的权限校验。</p>
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> TL = new ThreadLocal<>();

    /** 系统任务嵌套深度：0 表示普通请求线程。 */
    private static final ThreadLocal<Integer> SYSTEM_DEPTH = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        TL.set(user);
    }

    public static LoginUser get() {
        return TL.get();
    }

    public static LoginUser getRequired() {
        LoginUser u = TL.get();
        if (u == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED, "请先登录");
        }
        return u;
    }

    /** 在系统任务身份下执行：供定时任务等无登录用户的受控后台流程使用。 */
    public static void runAsSystem(Runnable action) {
        callAsSystem(() -> {
            action.run();
            return null;
        });
    }

    /** 在系统任务身份下执行并返回结果。 */
    public static <T> T callAsSystem(Supplier<T> action) {
        int depth = SYSTEM_DEPTH.get() == null ? 0 : SYSTEM_DEPTH.get();
        SYSTEM_DEPTH.set(depth + 1);
        try {
            return action.get();
        } finally {
            if (depth == 0) {
                SYSTEM_DEPTH.remove();
            } else {
                SYSTEM_DEPTH.set(depth);
            }
        }
    }

    /** 当前线程是否处于系统任务身份（只由 {@link #runAsSystem}/{@link #callAsSystem} 设置）。 */
    public static boolean isSystemMode() {
        Integer depth = SYSTEM_DEPTH.get();
        return depth != null && depth > 0;
    }

    public static void clear() {
        TL.remove();
        SYSTEM_DEPTH.remove();
    }
}
