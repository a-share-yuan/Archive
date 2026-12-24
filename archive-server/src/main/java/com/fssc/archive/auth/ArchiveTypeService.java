package com.fssc.archive.auth;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fssc.archive.auth.entity.SysArchiveType;
import com.fssc.archive.auth.mapper.SysArchiveTypeMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ArchiveTypeService {

    private final SysArchiveTypeMapper mapper;

    public List<SysArchiveType> listEnabled() {
        return mapper.selectList(Wrappers.<SysArchiveType>lambdaQuery()
                .eq(SysArchiveType::getEnabled, 1)
                .orderByAsc(SysArchiveType::getSortOrder));
    }

    public List<SysArchiveType> listAll() {
        return mapper.selectList(Wrappers.<SysArchiveType>lambdaQuery()
                .orderByAsc(SysArchiveType::getSortOrder));
    }

    public Set<String> enabledTypeCodes() {
        return listEnabled().stream()
                .map(SysArchiveType::getTypeCode)
                .collect(Collectors.toSet());
    }

    public SysArchiveType getById(Long id) {
        return mapper.selectById(id);
    }

    public void create(SysArchiveType entity) {
        entity.setCreateTime(LocalDateTime.now());
        if (entity.getEnabled() == null) entity.setEnabled(1);
        if (entity.getSortOrder() == null) entity.setSortOrder(100);
        if (entity.getBuiltin() == null) entity.setBuiltin(0);
        mapper.insert(entity);
    }

    public void update(SysArchiveType entity) {
        entity.setUpdateTime(LocalDateTime.now());
        entity.setBuiltin(null);
        mapper.updateById(entity);
    }

    public void delete(Long id) {
        SysArchiveType existing = mapper.selectById(id);
        if (existing == null) throw new IllegalArgumentException("档案类型不存在");
        if (Integer.valueOf(1).equals(existing.getBuiltin())) {
            throw new IllegalArgumentException("内置档案类型禁止删除");
        }
        mapper.deleteById(id);
    }
}