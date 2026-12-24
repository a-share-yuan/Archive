package com.fssc.archive.document.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 归档审批模式开关（配置项 {@code archive.approval.mode}）。
 *
 * <p>独立部署时归档审批可能跑在会计系统 FSSC，也可能要求在本机办结；两种形态不能各写一套代码，
 * 故用本开关只控制「向不向外部系统发起 FM_ARCHIVE」，审批单与结论落点始终是同一张表。</p>
 *
 * <ul>
 *   <li>{@code LOCAL}：只在本机审批，<b>不</b>调会计系统 {@code startFlow}；</li>
 *   <li>{@code FSSC}：只认外部流程回调，本机审批端点拒绝签署；</li>
 *   <li>{@code BOTH}（默认）：本机可审批，同时照常发起外部流程，谁先定论谁生效，后到的一方按重复回调忽略。</li>
 * </ul>
 */
@Component
public class ArchiveApprovalMode {

    public static final String LOCAL = "LOCAL";
    public static final String FSSC = "FSSC";
    public static final String BOTH = "BOTH";

    @Value("${archive.approval.mode:BOTH}")
    private String mode;

    /** 规范化后的模式；未配置或取值不认识时按 BOTH（两种入口都留着，不会把审批办死） */
    public String value() {
        String v = mode == null ? "" : mode.trim().toUpperCase(Locale.ROOT);
        if (LOCAL.equals(v) || FSSC.equals(v) || BOTH.equals(v)) {
            return v;
        }
        return BOTH;
    }

    /** 本机是否提供审批入口（LOCAL/BOTH） */
    public boolean localEnabled() {
        return !FSSC.equals(value());
    }

    /** 是否向会计系统发起 FM_ARCHIVE（FSSC/BOTH） */
    public boolean fsscEnabled() {
        return !LOCAL.equals(value());
    }
}
