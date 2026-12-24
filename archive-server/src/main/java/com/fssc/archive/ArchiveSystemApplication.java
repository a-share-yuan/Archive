package com.fssc.archive;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 会计档案管理系统 —— 独立启动类。
 *
 * <p><b>为什么是独立进程</b>：客户诉求是"档案系统应该嵌在会计系统里、凭证为唯一查找入口"，
 * 但"嵌"指的是<b>能力嵌入与查找入口统一</b>，不是<b>代码必须同进程</b>。
 * 独立进程 + 独立库 + 契约层对接，能同时满足：
 * <ul>
 *   <li>档案能力可单独部署、单独升级、单独交付给第三方；</li>
 *   <li>凭证穿透不因部署形态而断裂——由 {@code AccountingSystemPort} 契约 + 凭证穿透 API 保证；</li>
 *   <li>档案系统的写操作（归档/销毁）不污染会计系统主库的事务边界。</li>
 * </ul>
 *
 * <p><b>铁律</b>：本进程内<b>不得</b>出现 {@code com.fssc.system}、{@code com.fssc.sharing}、
 * {@code com.fssc.workflow}、{@code com.fssc.expense} 的 import；
 * 一切跨域访问走 {@code com.fssc.archive.integration} 契约层。
 */
@SpringBootApplication
@MapperScan({"com.fssc.archive.**.mapper", "com.fssc.archive.framework.log"})
@EnableScheduling
public class ArchiveSystemApplication {

    public static void main(String[] args) {
        SpringApplication.run(ArchiveSystemApplication.class, args);
    }
}
