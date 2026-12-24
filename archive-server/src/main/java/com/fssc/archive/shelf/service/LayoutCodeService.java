package com.fssc.archive.shelf.service;

import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.shelf.entity.ArArchiveBox;
import com.fssc.archive.shelf.entity.ArShelf;
import com.fssc.archive.shelf.mapper.ArArchiveBoxMapper;
import com.fssc.archive.shelf.mapper.ArShelfMapper;

/**
 * 盒号与货架号编码规则服务。
 *
 * <p>规则模板可通过 {@code archive.layout.shelf-code-format} 与
 * {@code archive.layout.box-code-format} 配置，避免档案员手敲编号时格式漂移、撞号。</p>
 */
@Service
public class LayoutCodeService {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-zA-Z]+)(?::(\\d+))?}");

    private final ArShelfMapper shelfMapper;
    private final ArArchiveBoxMapper boxMapper;
    private final String shelfCodeFormat;
    private final String boxCodeFormat;

    public LayoutCodeService(
            ArShelfMapper shelfMapper,
            ArArchiveBoxMapper boxMapper,
            @Value("${archive.layout.shelf-code-format:{area}-{row:2}-{col:2}-{layer:2}}") String shelfCodeFormat,
            @Value("${archive.layout.box-code-format:BX-{year}-{seq:3}}") String boxCodeFormat) {
        this.shelfMapper = shelfMapper;
        this.boxMapper = boxMapper;
        this.shelfCodeFormat = shelfCodeFormat;
        this.boxCodeFormat = boxCodeFormat;
    }

    /**
     * 按库房区域代码与排/列/层生成货架号。
     *
     * @param areaCode 库房区域代码，如 A
     * @param rowNo    排
     * @param colNo    列
     * @param layerNo  层
     * @return 生成后的货架号；与已有库位冲突时直接拒绝，提示调整排/列/层
     */
    public String suggestShelfCode(String areaCode, Integer rowNo, Integer colNo, Integer layerNo) {
        String area = normalizeAreaCode(areaCode);
        requirePositive(rowNo, "排");
        requirePositive(colNo, "列");
        requirePositive(layerNo, "层");
        String code = render(shelfCodeFormat, Map.of(
                "area", area,
                "row", String.valueOf(rowNo),
                "col", String.valueOf(colNo),
                "layer", String.valueOf(layerNo)));
        Long dup = shelfMapper.selectCount(new LambdaQueryWrapper<ArShelf>()
                .eq(ArShelf::getShelfCode, code));
        if (dup != null && dup > 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, "货架号已存在：" + code + "，请调整区域代码或排/列/层");
        }
        return code;
    }

    /**
     * 按年度生成下一个顺序盒号。
     *
     * @param archiveYear 档案年度，空时取当前年度
     * @return 如 BX-2026-001
     */
    public String suggestBoxCode(Integer archiveYear) {
        int year = archiveYear == null ? Year.now().getValue() : archiveYear;
        if (year < 1900 || year > 2200) {
            throw new BizException(ErrorCode.PARAM_INVALID, "档案年度不合法：" + year);
        }
        if (boxCodeFormat == null || boxCodeFormat.isBlank()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "盒号规则模板未配置");
        }
        Matcher seqMatcher = Pattern.compile("\\{seq(?::(\\d+))?}").matcher(boxCodeFormat);
        if (!seqMatcher.find()) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "盒号规则模板缺少 {seq} 占位符");
        }
        int width = seqMatcher.group(1) == null ? 1 : Integer.parseInt(seqMatcher.group(1));
        String head = render(boxCodeFormat.substring(0, seqMatcher.start()),
                Map.of("year", String.valueOf(year)));
        String tail = render(boxCodeFormat.substring(seqMatcher.end()),
                Map.of("year", String.valueOf(year)));
        List<ArArchiveBox> boxes = boxMapper.selectList(new LambdaQueryWrapper<ArArchiveBox>()
                .likeRight(ArArchiveBox::getBoxNo, head));
        long max = 0;
        if (boxes != null) {
            for (ArArchiveBox box : boxes) {
                String boxNo = box == null ? null : box.getBoxNo();
                if (boxNo == null || !boxNo.startsWith(head) || !boxNo.endsWith(tail)
                        || boxNo.length() < head.length() + tail.length()) {
                    continue;
                }
                String suffix = boxNo.substring(head.length(), boxNo.length() - tail.length());
                if (suffix.isEmpty() || !suffix.chars().allMatch(Character::isDigit)) {
                    continue;
                }
                try {
                    max = Math.max(max, Long.parseLong(suffix));
                } catch (NumberFormatException ignored) {
                    // 超长数字不是本规则生成的编号，不参与竞态
                }
            }
        }
        return head + String.format("%0" + width + "d", max + 1) + tail;
    }

    private static String normalizeAreaCode(String areaCode) {
        String value = areaCode == null ? "" : areaCode.trim().toUpperCase();
        if (value.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请先填写区域代码（如 A）");
        }
        if (!value.matches("[A-Z0-9]{1,6}")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "区域代码只允许 1-6 位字母或数字");
        }
        return value;
    }

    private static void requirePositive(Integer value, String label) {
        if (value == null || value <= 0) {
            throw new BizException(ErrorCode.PARAM_INVALID, label + "必须为正整数");
        }
    }

    static String render(String format, Map<String, String> values) {
        if (format == null) {
            throw new BizException(ErrorCode.SYSTEM_ERROR, "编号规则模板未配置");
        }
        if (format.isEmpty()) {
            return "";
        }
        Matcher matcher = PLACEHOLDER.matcher(format);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String key = matcher.group(1);
            String widthText = matcher.group(2);
            String raw = values.get(key);
            if (raw == null) {
                throw new BizException(ErrorCode.SYSTEM_ERROR, "编号规则模板占位符无效：" + key);
            }
            String rendered = raw;
            if (widthText != null) {
                int width = Integer.parseInt(widthText);
                if (raw.chars().allMatch(Character::isDigit)) {
                    rendered = String.format("%0" + width + "d", Long.parseLong(raw));
                } else if (rendered.length() > width) {
                    rendered = rendered.substring(rendered.length() - width);
                } else {
                    rendered = String.format("%-" + width + "s", rendered).replace(' ', '0');
                }
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(rendered));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
