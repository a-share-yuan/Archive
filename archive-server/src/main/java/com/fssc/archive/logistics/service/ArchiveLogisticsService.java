package com.fssc.archive.logistics.service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.framework.security.LoginUser;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.logistics.entity.ArLogistics;
import com.fssc.archive.logistics.mapper.ArLogisticsMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 实物物流服务：登记物流单、推进揽收/运输/签收/拒收/退回并追加轨迹。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveLogisticsService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final List<String> BIZ_TYPES = List.of("BORROW", "HANDOVER", "DESTROY");
    private static final List<String> TERMINAL = List.of("SIGNED", "RETURNED");

    private final ArLogisticsMapper logisticsMapper;
    private final OpArchiveMapper archiveMapper;
    private final ObjectMapper objectMapper;

    @Transactional(rollbackFor = Exception.class)
    public ArLogistics create(Map<String, Object> body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写物流单信息");
        }
        Long archiveId = longValue(body.get("archiveId"));
        if (archiveId == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请选择关联案卷");
        }
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "关联案卷不存在：" + archiveId);
        }
        ArLogistics row = new ArLogistics();
        row.setTenantId(TenantContext.getTenantId());
        row.setLogisticsNo(nextLogisticsNo());
        row.setBizType(normalizeBizType(body.get("bizType")));
        row.setBizId(longValue(body.get("bizId")));
        row.setArchiveId(archiveId);
        row.setArchiveNo(archive.getArchiveNo());
        row.setCarrier(normalizeCarrier(body.get("carrier")));
        row.setWaybillNo(trimToNull(body.get("waybillNo"), 64, "运单号"));
        row.setSender(requireText(body.get("sender"), 100, "寄件人"));
        row.setReceiver(requireText(body.get("receiver"), 100, "收件人"));
        row.setFromLocation(trimToNull(body.get("fromLocation"), 255, "寄出地点"));
        row.setToLocation(trimToNull(body.get("toLocation"), 255, "收件地点"));
        row.setRemark(trimToNull(body.get("remark"), 500, "备注"));
        row.setStatus("CREATED");
        row.setCreatedBy(currentUserId());
        row.setCreatedAt(LocalDateTime.now());
        row.setUpdatedAt(LocalDateTime.now());
        row.setTraceJson(appendTrace("[]", "CREATED", "登记物流单", null));
        logisticsMapper.insert(row);
        log.info("[物流] 新建 {} 案卷={} 类型={} 承运商={}", row.getLogisticsNo(),
                row.getArchiveNo(), row.getBizType(), row.getCarrier());
        return row;
    }

    public PageResult<ArLogistics> page(long pageNum, long pageSize, String status, String bizType, String keyword) {
        LambdaQueryWrapper<ArLogistics> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            qw.eq(ArLogistics::getStatus, status.trim().toUpperCase(Locale.ROOT));
        }
        if (bizType != null && !bizType.isBlank()) {
            qw.eq(ArLogistics::getBizType, bizType.trim().toUpperCase(Locale.ROOT));
        }
        if (keyword != null && !keyword.isBlank()) {
            String key = keyword.trim();
            qw.and(w -> w.like(ArLogistics::getLogisticsNo, key)
                    .or().like(ArLogistics::getWaybillNo, key)
                    .or().like(ArLogistics::getArchiveNo, key)
                    .or().like(ArLogistics::getSender, key)
                    .or().like(ArLogistics::getReceiver, key));
        }
        qw.orderByDesc(ArLogistics::getId);
        Page<ArLogistics> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        Page<ArLogistics> result = logisticsMapper.selectPage(page, qw);
        return PageResult.of(result.getRecords(), result.getTotal(), result.getCurrent(), result.getSize());
    }

    public ArLogistics require(Long id) {
        ArLogistics row = id == null ? null : logisticsMapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "物流单不存在：" + id);
        }
        return row;
    }

    /**
     * 推进物流状态或追加轨迹。
     *
     * @param id   物流单 ID
     * @param body {@code action}: DISPATCH/TRANSIT/SIGN/REJECT/RETURN/TRACE；
     *             {@code waybillNo}、{@code signer}、{@code note}
     */
    @Transactional(rollbackFor = Exception.class)
    public ArLogistics transition(Long id, Map<String, Object> body) {
        if (body == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少操作参数");
        }
        ArLogistics row = require(id);
        String action = upper(body.get("action"));
        if (action == null || action.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "缺少操作类型 action");
        }
        if (TERMINAL.contains(row.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "物流单已进入终态（" + row.getStatus() + "），不可再变更");
        }
        String note = trimToNull(body.get("note"), 500, "轨迹说明");
        switch (action) {
            case "DISPATCH" -> {
                requireStatus(row, "CREATED", "只有待揽收的物流单可以登记揽收");
                String waybill = trimToNull(body.get("waybillNo"), 64, "运单号");
                if (waybill != null) {
                    row.setWaybillNo(waybill);
                }
                if (row.getWaybillNo() == null || row.getWaybillNo().isBlank()) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "登记揽收前必须填写快递运单号");
                }
                ensureWaybillUnique(row);
                row.setStatus("PICKED");
                appendAndSave(row, action, note == null ? "承运商已揽收，运单号 " + row.getWaybillNo() : note);
            }
            case "TRANSIT" -> {
                requireStatus(row, "PICKED", "只有已揽收的物流单可以推进到运输中");
                row.setStatus("IN_TRANSIT");
                appendAndSave(row, action, note == null ? "运输途中" : note);
            }
            case "SIGN" -> {
                if (!List.of("PICKED", "IN_TRANSIT").contains(row.getStatus())) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "只有已揽收或运输中的物流单可以签收");
                }
                String signer = requireText(body.get("signer"), 100, "签收人");
                row.setSigner(signer);
                row.setSignedAt(LocalDateTime.now());
                row.setStatus("SIGNED");
                appendAndSave(row, action, note == null ? "签收人 " + signer + " 已签收" : note);
            }
            case "REJECT" -> {
                if (!List.of("PICKED", "IN_TRANSIT").contains(row.getStatus())) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "只有已揽收或运输中的物流单可以登记拒收");
                }
                if (note == null) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "登记拒收必须填写原因");
                }
                row.setStatus("REJECTED");
                appendAndSave(row, action, note);
            }
            case "RETURN" -> {
                if (!List.of("REJECTED", "IN_TRANSIT", "PICKED").contains(row.getStatus())) {
                    throw new BizException(ErrorCode.PARAM_INVALID, "当前状态不可登记退回完成");
                }
                row.setStatus("RETURNED");
                appendAndSave(row, action, note == null ? "实物已退回寄件人" : note);
            }
            case "TRACE" -> appendAndSave(row, action, note == null ? "轨迹更新" : note);
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "不支持的物流操作：" + action);
        }
        return row;
    }

    private void appendAndSave(ArLogistics row, String action, String note) {
        row.setTraceJson(appendTrace(row.getTraceJson(), action, note, currentUserName()));
        row.setUpdatedAt(LocalDateTime.now());
        logisticsMapper.updateById(row);
        log.info("[物流] {} {} -> {}：{}", row.getLogisticsNo(), action, row.getStatus(), note);
    }

    private void requireStatus(ArLogistics row, String expected, String message) {
        if (!expected.equals(row.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, message + "（当前状态：" + row.getStatus() + "）");
        }
    }

    private void ensureWaybillUnique(ArLogistics row) {
        if (row.getWaybillNo() == null || row.getWaybillNo().isBlank()) {
            return;
        }
        Long dup = logisticsMapper.selectCount(new LambdaQueryWrapper<ArLogistics>()
                .eq(ArLogistics::getWaybillNo, row.getWaybillNo())
                .ne(row.getId() != null, ArLogistics::getId, row.getId()));
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "运单号已登记：" + row.getWaybillNo());
        }
    }

    private String nextLogisticsNo() {
        String prefix = "WL-" + LocalDateTime.now().format(DAY) + "-";
        List<ArLogistics> rows = logisticsMapper.selectList(new LambdaQueryWrapper<ArLogistics>()
                .likeRight(ArLogistics::getLogisticsNo, prefix));
        long max = 0;
        if (rows != null) {
            for (ArLogistics row : rows) {
                String no = row.getLogisticsNo();
                if (no == null || !no.startsWith(prefix)) {
                    continue;
                }
                String suffix = no.substring(prefix.length());
                if (suffix.matches("\\d{1,9}")) {
                    max = Math.max(max, Long.parseLong(suffix));
                }
            }
        }
        return prefix + String.format("%03d", max + 1);
    }

    private String appendTrace(String existing, String action, String note, String actor) {
        List<Map<String, Object>> events = new ArrayList<>();
        if (existing != null && !existing.isBlank()) {
            try {
                events = objectMapper.readValue(existing, new TypeReference<List<Map<String, Object>>>() { });
            } catch (IOException ex) {
                events = new ArrayList<>();
            }
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("at", LocalDateTime.now().withNano(0).toString().replace('T', ' '));
        event.put("action", action);
        event.put("note", note);
        if (actor != null) {
            event.put("actor", actor);
        }
        events.add(event);
        try {
            return objectMapper.writeValueAsString(events);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "物流轨迹序列化失败");
        }
    }

    private static String normalizeBizType(Object value) {
        String text = value == null ? "BORROW" : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        if (!BIZ_TYPES.contains(text)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "不支持的物流业务类型：" + text);
        }
        return text;
    }

    private static String normalizeCarrier(Object value) {
        String text = value == null || String.valueOf(value).isBlank()
                ? "OTHER" : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
        if (!text.matches("[A-Z0-9_]{1,32}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "承运商代码不合法：" + text);
        }
        return text;
    }

    private static String upper(Object value) {
        return value == null ? null : String.valueOf(value).trim().toUpperCase(Locale.ROOT);
    }

    private static String requireText(Object value, int maxLength, String label) {
        String text = trimToNull(value, maxLength, label);
        if (text == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写" + label);
        }
        return text;
    }

    private static String trimToNull(Object value, int maxLength, String label) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() > maxLength) {
            throw new BizException(ErrorCode.PARAM_INVALID, label + "不能超过 " + maxLength + " 个字符");
        }
        return text;
    }

    private static Long longValue(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "数字字段不合法：" + value);
        }
    }

    private static Long currentUserId() {
        LoginUser user = UserContext.get();
        return user == null ? null : user.getUserId();
    }

    private static String currentUserName() {
        LoginUser user = UserContext.get();
        if (user == null) {
            return null;
        }
        return user.getRealName() != null && !user.getRealName().isBlank() ? user.getRealName() : user.getUsername();
    }
}
