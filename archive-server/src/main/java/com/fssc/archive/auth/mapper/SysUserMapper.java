package com.fssc.archive.auth.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.auth.entity.SysUser;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("SELECT * FROM sys_user WHERE username = #{username} AND del_flag = 0")
    SysUser selectByUsername(@Param("username") String username);

    @Update("UPDATE sys_user SET password_hash = #{hash}, pwd_updated_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updatePasswordHash(@Param("id") Long id, @Param("hash") String hash);

    @Update("UPDATE sys_user SET password_hash = #{hash}, pwd_updated_time = CURRENT_TIMESTAMP, update_time = CURRENT_TIMESTAMP, last_login_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updatePasswordHashWithTime(@Param("id") Long id, @Param("hash") String hash);

    @Update("UPDATE sys_user SET last_login_time = #{t}, update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int updateLastLogin(@Param("id") Long id, @Param("t") LocalDateTime t);

    /** 口令失败原子计数：达阈值自动置 locked_until。返回本次是否触发锁定。 */
    @Update("UPDATE sys_user SET fail_count = fail_count + 1, " +
            "locked_until = CASE WHEN fail_count + 1 >= #{threshold} THEN #{lockedUntil} ELSE locked_until END, " +
            "update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int recordFailure(@Param("id") Long id, @Param("threshold") int threshold,
                      @Param("lockedUntil") LocalDateTime lockedUntil);

    @Update("UPDATE sys_user SET fail_count = 0, locked_until = NULL, update_time = CURRENT_TIMESTAMP WHERE id = #{id}")
    int recordSuccess(@Param("id") Long id);

    @Select("SELECT DISTINCT u.* FROM sys_user u JOIN sys_admin_group_member gm ON gm.username = u.username " +
            "WHERE gm.group_code = #{groupCode} AND u.del_flag = 0")
    List<SysUser> selectByAdminGroup(@Param("groupCode") String groupCode);
}
