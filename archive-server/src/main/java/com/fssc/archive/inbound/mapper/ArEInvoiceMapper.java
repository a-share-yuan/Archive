package com.fssc.archive.inbound.mapper;

import org.apache.ibatis.annotations.Mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fssc.archive.inbound.entity.ArEInvoice;

/** 数电票结构化要素 Mapper。 */
@Mapper
public interface ArEInvoiceMapper extends BaseMapper<ArEInvoice> {
}
