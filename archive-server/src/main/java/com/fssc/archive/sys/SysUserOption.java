package com.fssc.archive.sys;

public record SysUserOption(
        Long id,
        String username,
        String realName,
        Long companyId,
        Long deptId
) {
    public static SysUserOption from(com.fssc.archive.auth.entity.SysUser user) {
        return new SysUserOption(
                user.getId(), user.getUsername(), user.getRealName(),
                user.getCompanyId(), user.getDeptId());
    }
}
