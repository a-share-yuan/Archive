package com.fssc.archive.document.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fssc.archive.common.core.Result;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ArchiveStatsControllerTest {

    @Test
    void readsUppercaseAggregateAliasesAndFillsMissingMonths() {
        OpArchiveMapper mapper = mock(OpArchiveMapper.class);
        List<Map<String, Object>> grouped = List.of(Map.of("K", "VOUCHER", "V", 2));
        YearMonth current = YearMonth.now();
        when(mapper.selectMaps(any())).thenReturn(grouped, grouped, grouped,
                List.of(Map.of("Y", current.getYear(), "M", current.getMonthValue(), "V", 2)));
        ArchiveStatsController controller = new ArchiveStatsController(mapper);

        Result<Map<String, Object>> result = controller.overview(6);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> monthly = (List<Map<String, Object>>) result.getData().get("monthly");
        assertEquals(6, monthly.size());
        assertEquals(current.toString(), monthly.getLast().get("key"));
        assertEquals(2L, monthly.getLast().get("value"));
        assertEquals(0L, monthly.getFirst().get("value"));
    }
}
