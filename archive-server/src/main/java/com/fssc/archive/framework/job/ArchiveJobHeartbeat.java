package com.fssc.archive.framework.job;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 作业心跳（档案系统本地实现）。
 *
 * <p>仅维护进程内最近执行时间、次数与错误，供运行状态查询；不承担跨实例选主。
 * 多实例部署时需替换为基于数据库或 Redis 的分布式实现，{@link #run(String, Runnable)}
 * 与 {@link #lastRunAt(String)} 接口可保持不变。</p>
 */
@Slf4j
@Component
public class ArchiveJobHeartbeat {

    private final Map<String, LocalDateTime> lastRun = new ConcurrentHashMap<>();
    private final Map<String, Long> runCount = new ConcurrentHashMap<>();
    private final Map<String, String> lastError = new ConcurrentHashMap<>();

    /**
     * 执行作业体并记录心跳。
     *
     * @param jobName 作业名
     * @param body    作业体
     */
    public void run(String jobName, Runnable body) {
        try {
            body.run();
            lastRun.put(jobName, LocalDateTime.now());
            runCount.merge(jobName, 1L, Long::sum);
            lastError.remove(jobName);
        } catch (Exception ex) {
            lastRun.put(jobName, LocalDateTime.now());
            lastError.put(jobName, ex.getMessage());
            log.error("[档案作业] {} 执行失败: {}", jobName, ex.getMessage(), ex);
            throw ex;
        }
    }

    /** 作业最近一次执行时间；未执行过返回 null。 */
    public LocalDateTime lastRunAt(String jobName) {
        return lastRun.get(jobName);
    }

    /** 作业累计执行次数。 */
    public long runCount(String jobName) {
        return runCount.getOrDefault(jobName, 0L);
    }

    /** 作业最近一次错误信息；无错返回 null。 */
    public String lastError(String jobName) {
        return lastError.get(jobName);
    }
}
