package com.fssc.archive.inbound.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.inbound.entity.ArVoucherReconcile;

/** 票面/入账一致性比对结果 Mapper。 */
@Mapper
public interface ArVoucherReconcileMapper extends BaseMapper<ArVoucherReconcile> {
}
