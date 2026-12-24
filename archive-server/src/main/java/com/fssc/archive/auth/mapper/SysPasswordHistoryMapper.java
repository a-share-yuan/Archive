package com.fssc.archive.auth.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.*;
import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.auth.entity.SysPasswordHistory;

@Mapper
public interface SysPasswordHistoryMapper extends BaseMapper<SysPasswordHistory> {
    @Select("SELECT password_hash FROM sys_password_history WHERE username=#{u} ORDER BY create_time DESC")
    List<String> recentHashes(@Param("u") String username, @Param("page") Page<String> page);
}
