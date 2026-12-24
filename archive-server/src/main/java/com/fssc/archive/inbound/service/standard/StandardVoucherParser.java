package com.fssc.archive.inbound.service.standard;

import com.fssc.archive.inbound.dto.StandardVoucherDTO;
import com.fssc.archive.inbound.enums.StandardVoucherKind;

public interface StandardVoucherParser {
    StandardVoucherKind kind();
    StandardVoucherDTO parse(String xml);
}
