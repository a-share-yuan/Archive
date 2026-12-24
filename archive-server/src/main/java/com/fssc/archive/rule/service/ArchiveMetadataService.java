package com.fssc.archive.rule.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveSearchIndexService;
import com.fssc.archive.framework.db.ArchiveDatabaseDialect;
import com.fssc.archive.framework.org.OrgGuard;
import com.fssc.archive.framework.tenant.TenantContext;
import com.fssc.archive.rule.entity.ArArchiveMetadata;
import com.fssc.archive.rule.entity.ArMetadataTemplate;
import com.fssc.archive.rule.mapper.ArArchiveMetadataMapper;
import com.fssc.archive.rule.mapper.ArMetadataTemplateMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class ArchiveMetadataService {

    private final ArMetadataTemplateMapper templateMapper;
    private final ArArchiveMetadataMapper metadataMapper;
    private final OpArchiveMapper archiveMapper;
    private final OrgGuard orgGuard;
    private final ObjectMapper objectMapper;
    private final ArchiveSearchIndexService searchIndexService;

    public List<ArMetadataTemplate> listTemplates(String bizType) {
        LambdaQueryWrapper<ArMetadataTemplate> query = new LambdaQueryWrapper<>();
        if (bizType != null && !bizType.isBlank()) {
            query.eq(ArMetadataTemplate::getBizType, bizType);
        }
        return templateMapper.selectList(query.orderByDesc(ArMetadataTemplate::getId));
    }

    @Transactional(rollbackFor = Exception.class)
    public Long saveTemplate(ArMetadataTemplate template) {
        if (template == null || template.getTemplateCode() == null || !template.getTemplateCode().matches("[A-Za-z0-9_-]{2,64}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "模板编码须为 2-64 位字母、数字、下划线或短横线");
        }
        if (template.getTemplateName() == null || template.getTemplateName().isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写模板名称");
        }
        List<Map<String, Object>> fields = readFields(template.getFieldsJson());
        if (fields.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请至少配置一个元数据字段");
        }
        Set<String> codes = new LinkedHashSet<>();
        for (Map<String, Object> field : fields) {
            String code = text(field.get("code"));
            if (code == null || !code.matches("[A-Za-z][A-Za-z0-9_]{0,63}") || !codes.add(code)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "元数据字段编码须唯一且以字母开头");
            }
            String label = text(field.get("label"));
            if (label == null || label.length() > 120) {
                throw new BizException(ErrorCode.PARAM_INVALID, "元数据字段名称须为 1-120 字");
            }
            String type = blankToDefault(text(field.get("type")), "text");
            if (!List.of("text", "number", "date").contains(type)) {
                throw new BizException(ErrorCode.PARAM_INVALID, "不支持的元数据字段类型：" + type);
            }
        }
        template.setFieldsJson(writeFields(fields));
        template.setTemplateCode(template.getTemplateCode().trim());
        template.setTemplateName(template.getTemplateName().trim());
        template.setBizType(blankToNull(template.getBizType()));
        template.setEnabled(template.getEnabled() == null || template.getEnabled());
        template.setTenantId(TenantContext.getTenantId());
        if (template.getId() == null) {
            templateMapper.insert(template);
        } else {
            templateMapper.updateById(template);
        }
        return template.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteTemplate(Long id) {
        templateMapper.hardDelete(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<ArArchiveMetadata> materialize(Long archiveId, String archiveType) {
        ArMetadataTemplate template = resolveTemplate(archiveType);
        if (template == null) {
            return List.of();
        }
        List<ArArchiveMetadata> existing = metadataMapper.selectList(new LambdaQueryWrapper<ArArchiveMetadata>()
                .eq(ArArchiveMetadata::getArchiveId, archiveId));
        Map<String, ArArchiveMetadata> existingByCode = new LinkedHashMap<>();
        for (ArArchiveMetadata row : existing) {
            existingByCode.put(row.getFieldCode(), row);
        }
        List<Map<String, Object>> fields = readFields(template.getFieldsJson());
        Set<String> currentCodes = new LinkedHashSet<>();
        List<ArArchiveMetadata> rows = new ArrayList<>(fields.size());
        List<Long> staleIds = new ArrayList<>();
        int sort = 0;
        for (Map<String, Object> field : fields) {
            String code = text(field.get("code"));
            currentCodes.add(code);
            ArArchiveMetadata row = existingByCode.get(code);
            boolean isNew = row == null;
            if (isNew) {
                row = new ArArchiveMetadata();
                row.setArchiveId(archiveId);
                row.setTenantId(TenantContext.getTenantId());
            }
            row.setTemplateId(template.getId());
            row.setFieldCode(code);
            row.setFieldName(text(field.get("label")));
            row.setFieldType(blankToDefault(text(field.get("type")), "text"));
            row.setRequired(Boolean.TRUE.equals(field.get("required")));
            row.setSortNo(++sort);
            if (isNew) {
                metadataMapper.insert(row);
            } else {
                metadataMapper.updateById(row);
            }
            rows.add(row);
        }
        for (ArArchiveMetadata row : existing) {
            if (!currentCodes.contains(row.getFieldCode()) && row.getId() != null) {
                staleIds.add(row.getId());
            }
        }
        if (!staleIds.isEmpty()) {
            metadataMapper.hardDeleteByIds(TenantContext.getTenantId(), staleIds);
        }
        return rows;
    }

    public List<ArArchiveMetadata> listByArchive(Long archiveId) {
        OpArchive archive = requireVisible(archiveId);
        ArMetadataTemplate template = resolveTemplate(archive.getArchiveType());
        if (template == null) {
            return List.of();
        }
        List<ArArchiveMetadata> existing = metadataMapper.selectList(new LambdaQueryWrapper<ArArchiveMetadata>()
                .eq(ArArchiveMetadata::getArchiveId, archiveId));
        Map<String, ArArchiveMetadata> existingByCode = new LinkedHashMap<>();
        for (ArArchiveMetadata row : existing) {
            existingByCode.put(row.getFieldCode(), row);
        }
        List<Map<String, Object>> fields = readFields(template.getFieldsJson());
        List<ArArchiveMetadata> rows = new ArrayList<>(fields.size());
        int sort = 0;
        for (Map<String, Object> field : fields) {
            String code = text(field.get("code"));
            ArArchiveMetadata row = existingByCode.get(code);
            if (row == null) {
                row = new ArArchiveMetadata();
                row.setArchiveId(archiveId);
                row.setTemplateId(template.getId());
                row.setFieldCode(code);
            }
            row.setFieldName(text(field.get("label")));
            row.setFieldType(blankToDefault(text(field.get("type")), "text"));
            row.setRequired(Boolean.TRUE.equals(field.get("required")));
            row.setSortNo(++sort);
            rows.add(row);
        }
        return rows;
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveValues(Long archiveId, Map<String, String> values) {
        OpArchive archive = requireVisible(archiveId);
        if (!"PENDING".equals(archive.getArchiveStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "仅待归档案卷可维护元数据");
        }
        ArMetadataTemplate template = resolveTemplate(archive.getArchiveType());
        if (template == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "当前档案类型未配置元数据模板");
        }
        List<Map<String, Object>> fields = readFields(template.getFieldsJson());
        Set<String> known = new LinkedHashSet<>();
        for (Map<String, Object> field : fields) {
            known.add(text(field.get("code")));
        }
        Map<String, String> safeValues = values == null ? Map.of() : values;
        Set<String> unknown = new LinkedHashSet<>(safeValues.keySet());
        unknown.removeAll(known);
        if (!unknown.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "包含未配置的元数据字段：" + String.join("、", unknown));
        }
        for (String value : safeValues.values()) {
            if (value != null && value.length() > 1000) {
                throw new BizException(ErrorCode.PARAM_INVALID, "元数据值不能超过 1000 字");
            }
        }

        List<ArArchiveMetadata> rows = materialize(archiveId, archive.getArchiveType());
        Map<String, ArArchiveMetadata> rowsByCode = new LinkedHashMap<>();
        for (ArArchiveMetadata row : rows) {
            rowsByCode.put(row.getFieldCode(), row);
            if (safeValues.containsKey(row.getFieldCode())) {
                row.setFieldValue(blankToNull(safeValues.get(row.getFieldCode())));
                metadataMapper.updateById(row);
            }
        }
        for (Map<String, Object> field : fields) {
            if (!Boolean.TRUE.equals(field.get("required"))) {
                continue;
            }
            String code = text(field.get("code"));
            ArArchiveMetadata row = rowsByCode.get(code);
            String value = safeValues.containsKey(code) ? safeValues.get(code) : row == null ? null : row.getFieldValue();
            if (value == null || value.isBlank()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "请填写必填元数据：" + text(field.get("label")));
            }
        }
        // 著录值同步进检索索引：自定义字段（合同号、客户名等）应可直接被全文检索命中。
        try {
            searchIndexService.indexMetadata(archiveId);
        } catch (Exception error) {
            log.warn("档案 {} 元数据全文索引失败（不影响著录保存）: {}", archiveId, error.getMessage());
        }
    }

    private OpArchive requireVisible(Long archiveId) {
        OpArchive archive = archiveMapper.selectById(archiveId);
        if (archive == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案不存在：" + archiveId);
        }
        orgGuard.assertVisible(archive.getCompanyId(), archive.getFilingUserId());
        return archive;
    }

    private ArMetadataTemplate resolveTemplate(String archiveType) {
        ArMetadataTemplate exact = ArchiveDatabaseDialect.selectFirst(templateMapper,
                new LambdaQueryWrapper<ArMetadataTemplate>()
                        .eq(ArMetadataTemplate::getBizType, archiveType)
                        .eq(ArMetadataTemplate::getEnabled, true)
                        .orderByDesc(ArMetadataTemplate::getId));
        if (exact != null) {
            return exact;
        }
        return ArchiveDatabaseDialect.selectFirst(templateMapper,
                new LambdaQueryWrapper<ArMetadataTemplate>()
                        .isNull(ArMetadataTemplate::getBizType)
                        .eq(ArMetadataTemplate::getEnabled, true)
                        .orderByDesc(ArMetadataTemplate::getId));
    }

    private List<Map<String, Object>> readFields(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<Map<String, Object>> fields = objectMapper.readValue(json, new TypeReference<>() { });
            if (fields.size() > 50) {
                throw new BizException(ErrorCode.PARAM_INVALID, "一个模板最多配置 50 个元数据字段");
            }
            return fields;
        } catch (BizException error) {
            throw error;
        } catch (Exception error) {
            throw new BizException(ErrorCode.PARAM_INVALID, "元数据字段配置格式错误");
        }
    }

    private String writeFields(List<Map<String, Object>> fields) {
        try {
            return objectMapper.writeValueAsString(fields);
        } catch (Exception error) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "元数据字段配置保存失败");
        }
    }

    private String text(Object value) {
        if (value == null) return null;
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
