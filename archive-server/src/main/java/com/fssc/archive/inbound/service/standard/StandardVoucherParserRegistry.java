package com.fssc.archive.inbound.service.standard;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.fssc.archive.inbound.enums.StandardVoucherKind;

@Component
public class StandardVoucherParserRegistry {

    private final Map<StandardVoucherKind, StandardVoucherParser> parsers = new EnumMap<>(StandardVoucherKind.class);

    public StandardVoucherParserRegistry(List<StandardVoucherParser> parserList) {
        for (StandardVoucherParser parser : parserList) {
            parsers.put(parser.kind(), parser);
        }
    }

    public StandardVoucherParser get(StandardVoucherKind kind) {
        StandardVoucherParser parser = parsers.get(kind);
        if (parser == null) {
            throw new IllegalArgumentException("电子凭证解析器未配置：" + kind);
        }
        return parser;
    }
}
