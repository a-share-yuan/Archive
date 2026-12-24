package com.fssc.archive.receipt.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fssc.archive.common.core.ErrorCode;
import com.fssc.archive.common.core.PageResult;
import com.fssc.archive.common.exception.BizException;
import com.fssc.archive.document.entity.OpArchive;
import com.fssc.archive.document.entity.OpArchiveItem;
import com.fssc.archive.document.mapper.OpArchiveItemMapper;
import com.fssc.archive.document.mapper.OpArchiveMapper;
import com.fssc.archive.document.service.ArchiveService;
import com.fssc.archive.framework.security.UserContext;
import com.fssc.archive.lifecycle.entity.ArHandover;
import com.fssc.archive.lifecycle.mapper.ArHandoverMapper;
import com.fssc.archive.receipt.entity.ArArchiveReceipt;
import com.fssc.archive.receipt.entity.ArArchiveReceiptItem;
import com.fssc.archive.receipt.mapper.ArArchiveReceiptItemMapper;
import com.fssc.archive.receipt.mapper.ArArchiveReceiptMapper;
import com.fssc.archive.shelf.service.ShelfService;
import com.fssc.archive.sys.SysAdminService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 档案接收移交清单服务。
 *
 * <p>创建时按档案号（精确或前缀）解析案卷并快照，确认后写入 ar_handover(TRANSFER) 交接台账，
 * 形成「接收清单 → 交接台账 → 档案」的可核对链路；已确认清单不可重复确认。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArchiveReceiptService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final String FONT_RESOURCE = "fonts/DroidSansFallbackFull.ttf";

    private final ArArchiveReceiptMapper receiptMapper;
    private final ArArchiveReceiptItemMapper itemMapper;
    private final OpArchiveMapper archiveMapper;
    private final OpArchiveItemMapper archiveItemMapper;
    private final ArHandoverMapper handoverMapper;
    private final ArchiveService archiveService;
    private final ShelfService shelfService;
    private final SysAdminService sysAdminService;

    // ==================== 增删改 ====================

    @Transactional(rollbackFor = Exception.class)
    public ArArchiveReceipt create(Map<String, Object> body) {
        List<String> numbers = numbersOf(body);
        if (numbers.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请至少添加一卷档案");
        }
        ArArchiveReceipt receipt = new ArArchiveReceipt();
        receipt.setReceiptNo(nextReceiptNo());
        applyParties(receipt, body);
        receipt.setStatus("DRAFT");
        receipt.setCreatedBy(currentUserId());
        receipt.setCreatedAt(LocalDateTime.now());
        List<ArArchiveReceiptItem> items = resolveItems(numbers, receipt);
        fillTotals(receipt, items);
        receiptMapper.insert(receipt);
        for (ArArchiveReceiptItem item : items) {
            item.setReceiptId(receipt.getId());
            itemMapper.insert(item);
        }
        return receipt;
    }

    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, Map<String, Object> body) {
        ArArchiveReceipt receipt = require(id);
        if ("CONFIRMED".equals(receipt.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已确认的接收清单不可修改");
        }
        List<String> numbers = numbersOf(body);
        if (numbers.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请至少添加一卷档案");
        }
        applyParties(receipt, body);
        List<ArArchiveReceiptItem> items = resolveItems(numbers, receipt);
        fillTotals(receipt, items);
        receiptMapper.updateById(receipt);
        itemMapper.delete(new LambdaQueryWrapper<ArArchiveReceiptItem>()
                .eq(ArArchiveReceiptItem::getReceiptId, id));
        for (ArArchiveReceiptItem item : items) {
            item.setReceiptId(id);
            itemMapper.insert(item);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        ArArchiveReceipt receipt = require(id);
        if ("CONFIRMED".equals(receipt.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "已确认的接收清单不可删除");
        }
        itemMapper.delete(new LambdaQueryWrapper<ArArchiveReceiptItem>()
                .eq(ArArchiveReceiptItem::getReceiptId, id));
        receiptMapper.deleteById(id);
    }

    // ==================== 查询 ====================

    public PageResult<ArArchiveReceipt> page(long pageNum, long pageSize, String status,
                                             LocalDate from, LocalDate to, String keyword) {
        LambdaQueryWrapper<ArArchiveReceipt> qw = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) qw.eq(ArArchiveReceipt::getStatus, status);
        if (from != null) qw.ge(ArArchiveReceipt::getReceiptDate, from);
        if (to != null) qw.le(ArArchiveReceipt::getReceiptDate, to);
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(ArArchiveReceipt::getReceiptNo, keyword.trim())
                    .or().like(ArArchiveReceipt::getFromParty, keyword.trim())
                    .or().like(ArArchiveReceipt::getToParty, keyword.trim()));
        }
        qw.orderByDesc(ArArchiveReceipt::getId);
        Page<ArArchiveReceipt> page = Page.of(Math.max(1, pageNum), Math.max(1, pageSize));
        receiptMapper.selectPage(page, qw);
        List<ArArchiveReceipt> rows = page.getRecords();
        Set<Long> userIds = new HashSet<>();
        rows.forEach(r -> {
            if (r.getCreatedBy() != null) userIds.add(r.getCreatedBy());
            if (r.getConfirmedBy() != null) userIds.add(r.getConfirmedBy());
        });
        Map<Long, String> names = sysAdminService.displayNames(userIds);
        for (ArArchiveReceipt row : rows) {
            row.setCreatedByName(row.getCreatedBy() == null ? null : names.get(row.getCreatedBy()));
            row.setConfirmedByName(row.getConfirmedBy() == null ? null : names.get(row.getConfirmedBy()));
        }
        return PageResult.of(rows, page.getTotal(), pageNum, pageSize);
    }

    public Map<String, Object> detail(Long id) {
        ArArchiveReceipt receipt = require(id);
        Map<String, Object> out = new HashMap<>();
        out.put("receipt", receipt);
        out.put("items", itemMapper.selectList(new LambdaQueryWrapper<ArArchiveReceiptItem>()
                .eq(ArArchiveReceiptItem::getReceiptId, id)
                .orderByAsc(ArArchiveReceiptItem::getSeqNo)));
        return out;
    }

    // ==================== 确认 ====================

    /** 确认清单：状态置 CONFIRMED，逐卷写 ar_handover(TRANSFER)，已确认幂等拒绝。 */
    @Transactional(rollbackFor = Exception.class)
    public ArArchiveReceipt confirm(Long id) {
        ArArchiveReceipt receipt = require(id);
        if ("CONFIRMED".equals(receipt.getStatus())) {
            throw new BizException(ErrorCode.PARAM_INVALID, "接收清单已确认，请勿重复操作");
        }
        List<ArArchiveReceiptItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<ArArchiveReceiptItem>()
                        .eq(ArArchiveReceiptItem::getReceiptId, id)
                        .orderByAsc(ArArchiveReceiptItem::getSeqNo));
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "接收清单没有明细，无法确认");
        }
        int seq = 1;
        for (ArArchiveReceiptItem item : items) {
            if (item.getArchiveId() == null) continue;
            OpArchive archive = archiveService.getById(item.getArchiveId());
            ArHandover handover = new ArHandover();
            handover.setHandoverNo(receipt.getReceiptNo() + "-" + String.format("%03d", seq++));
            handover.setArchiveId(archive.getId());
            handover.setAction("TRANSFER");
            handover.setFromParty(receipt.getFromParty());
            handover.setToParty(receipt.getToParty());
            handover.setBoxId(archive.getBoxId());
            handover.setShelfCode(archive.getShelfCode());
            handover.setOperatorId(currentUserId());
            handover.setActualAt(LocalDateTime.now());
            handover.setStatus("COMPLETED");
            handover.setConditionCheck("INTACT");
            handover.setRemark("接收清单 " + receipt.getReceiptNo());
            handoverMapper.insert(handover);
        }
        receipt.setStatus("CONFIRMED");
        receipt.setConfirmedBy(currentUserId());
        receipt.setConfirmedAt(LocalDateTime.now());
        receiptMapper.updateById(receipt);
        log.info("[接收] 清单 {} 已确认，共 {} 卷", receipt.getReceiptNo(), receipt.getVolumeCount());
        return receipt;
    }

    // ==================== PDF ====================

    /** 导出移交清单 PDF（A4 横向，中文字体走项目内置字体）。 */
    public byte[] pdf(Long id) {
        ArArchiveReceipt receipt = require(id);
        List<ArArchiveReceiptItem> items = itemMapper.selectList(
                new LambdaQueryWrapper<ArArchiveReceiptItem>()
                        .eq(ArArchiveReceiptItem::getReceiptId, id)
                        .orderByAsc(ArArchiveReceiptItem::getSeqNo));
        try (PDDocument document = new PDDocument();
             InputStream fontInput = new ClassPathResource(FONT_RESOURCE).getInputStream()) {
            PDFont font = PDType0Font.load(document, new ByteArrayInputStream(fontInput.readAllBytes()), true);
            // 内置 CJK 字体不含拉丁字形（清单号 RECEIPT-… 会直接抛 glyphId 缺失），
            // 西文/数字一律走 Helvetica，按码点分段绘制。
            PDFont latin = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDPage page = new PDPage(landscape());
            document.addPage(page);
            float margin = 36f;
            float y = page.getMediaBox().getHeight() - margin;
            PDPageContentStream content = new PDPageContentStream(document, page);
            try {
                y = text(content, font, latin, 16, margin, y, "档案接收移交清单");
                y = text(content, font, latin, 9, margin, y - 4,
                        "清单号：" + receipt.getReceiptNo() + "    接收日期：" + receipt.getReceiptDate()
                                + "    状态：" + ("CONFIRMED".equals(receipt.getStatus()) ? "已确认" : "草稿"));
                y = text(content, font, latin, 9, margin, y - 2,
                        "移交方：" + safe(receipt.getFromParty()) + "    接收方：" + safe(receipt.getToParty()));
                y -= 8;
                float[] widths = {28f, 112f, 230f, 46f, 92f, 78f, 46f, 46f};
                String[] headers = {"序号", "档案号", "题名", "年度", "盒号", "货架号", "件数", "页数"};
                y = row(content, font, latin, 9, margin, y, widths, headers, true);
                for (ArArchiveReceiptItem item : items) {
                    if (y < margin + 60) {
                        content.close();
                        PDPage next = new PDPage(landscape());
                        document.addPage(next);
                        content = new PDPageContentStream(document, next);
                        y = next.getMediaBox().getHeight() - margin;
                        y = row(content, font, latin, 9, margin, y, widths, headers, true);
                    }
                    y = row(content, font, latin, 8.5f, margin, y, widths, new String[] {
                            String.valueOf(item.getSeqNo()), safe(item.getArchiveNo()),
                            safe(item.getTitle()), item.getArchiveYear() == null ? "" : String.valueOf(item.getArchiveYear()),
                            safe(item.getBoxNo()), safe(item.getShelfCode()),
                            String.valueOf(item.getVolumeCount() == null ? 1 : item.getVolumeCount()),
                            item.getPageCount() == null ? "" : String.valueOf(item.getPageCount())
                    }, false);
                }
                y -= 10;
                y = text(content, font, latin, 9, margin, y,
                        "合计：" + receipt.getVolumeCount() + " 卷 / " + receipt.getItemCount() + " 件");
                y -= 6;
                text(content, font, latin, 9, margin, y, "移交人签字：________________    接收人签字：________________    日期：________________");
            } finally {
                content.close();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            log.error("[接收] 生成 PDF 失败 id={}", id, e);
            throw new BizException(ErrorCode.SYSTEM_ERROR, "接收清单 PDF 生成失败");
        }
    }

    // ==================== 内部实现 ====================

    private List<ArArchiveReceiptItem> resolveItems(List<String> numbers, ArArchiveReceipt receipt) {
        List<ArArchiveReceiptItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int seq = 1;
        for (String number : numbers) {
            String trimmed = number == null ? "" : number.trim();
            if (trimmed.isEmpty() || !seen.add(trimmed)) continue;
            List<OpArchive> matches = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                    .eq(OpArchive::getArchiveNo, trimmed));
            if (matches.isEmpty()) {
                matches = archiveMapper.selectList(new LambdaQueryWrapper<OpArchive>()
                        .likeRight(OpArchive::getArchiveNo, trimmed));
            }
            if (matches.isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "未找到档案：" + trimmed);
            }
            if (matches.size() > 1) {
                String candidates = matches.stream().limit(5).map(OpArchive::getArchiveNo)
                        .collect(Collectors.joining("、"));
                throw new BizException(ErrorCode.PARAM_INVALID,
                        "档案号前缀匹配到多卷，请填写完整档案号：" + trimmed + "（候选：" + candidates + "）");
            }
            OpArchive archive = archiveService.getById(matches.getFirst().getId());
            if ("DISPOSED".equals(archive.getArchiveStatus())) {
                throw new BizException(ErrorCode.PARAM_INVALID, "已销毁档案不可移交：" + archive.getArchiveNo());
            }
            shelfService.fillArchiveLocations(List.of(archive));
            ArArchiveReceiptItem item = new ArArchiveReceiptItem();
            item.setSeqNo(seq++);
            item.setArchiveId(archive.getId());
            item.setArchiveNo(archive.getArchiveNo());
            item.setTitle(archive.getTitle());
            item.setArchiveType(archive.getArchiveType());
            item.setArchiveYear(archive.getArchiveYear());
            item.setVolumeCount(1);
            item.setPageCount(pageCount(archive.getId()));
            item.setBoxNo(archive.getBoxNo());
            item.setShelfCode(archive.getShelfCode());
            item.setRemark(null);
            items.add(item);
        }
        if (items.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "没有有效档案号");
        }
        return items;
    }

    private void fillTotals(ArArchiveReceipt receipt, List<ArArchiveReceiptItem> items) {
        receipt.setVolumeCount(items.size());
        int itemCount = 0;
        for (ArArchiveReceiptItem item : items) {
            Long count = archiveItemMapper.selectCount(new LambdaQueryWrapper<OpArchiveItem>()
                    .eq(OpArchiveItem::getArchiveId, item.getArchiveId()));
            itemCount += count == null ? 0 : count.intValue();
        }
        receipt.setItemCount(itemCount);
    }

    private Integer pageCount(Long archiveId) {
        QueryWrapper<OpArchiveItem> qw = new QueryWrapper<>();
        qw.select("COALESCE(SUM(page_count),0) AS pages").eq("archive_id", archiveId);
        List<Map<String, Object>> rows = archiveItemMapper.selectMaps(qw);
        if (rows.isEmpty()) return 0;
        Object value = rows.getFirst().values().stream().findFirst().orElse(0);
        return value instanceof Number n ? n.intValue() : 0;
    }

    private void applyParties(ArArchiveReceipt receipt, Map<String, Object> body) {
        String fromParty = text(body.get("fromParty"));
        String toParty = text(body.get("toParty"));
        if (fromParty == null || fromParty.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写移交方");
        }
        if (toParty == null || toParty.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "请填写接收方");
        }
        receipt.setFromParty(fromParty.trim());
        receipt.setToParty(toParty.trim());
        String date = text(body.get("receiptDate"));
        receipt.setReceiptDate(date == null || date.isBlank() ? LocalDate.now()
                : LocalDate.parse(date.substring(0, 10)));
        receipt.setRemark(text(body.get("remark")));
    }

    @SuppressWarnings("unchecked")
    private List<String> numbersOf(Map<String, Object> body) {
        Object raw = body.get("archiveNumbers");
        if (raw instanceof List<?> list) {
            return list.stream().filter(Objects::nonNull).map(String::valueOf).toList();
        }
        String single = text(body.get("archiveNumbers"));
        if (single == null || single.isBlank()) return List.of();
        return List.of(single.split("[,\\n]"));
    }

    private ArArchiveReceipt require(Long id) {
        ArArchiveReceipt receipt = id == null ? null : receiptMapper.selectById(id);
        if (receipt == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "接收清单不存在：" + id);
        }
        return receipt;
    }

    private String nextReceiptNo() {
        String prefix = "RECEIPT-" + LocalDate.now().format(DAY) + "-";
        List<ArArchiveReceipt> rows = receiptMapper.selectList(new LambdaQueryWrapper<ArArchiveReceipt>()
                .likeRight(ArArchiveReceipt::getReceiptNo, prefix)
                .select(ArArchiveReceipt::getReceiptNo));
        int max = 0;
        for (ArArchiveReceipt row : rows) {
            try {
                max = Math.max(max, Integer.parseInt(row.getReceiptNo().substring(prefix.length())));
            } catch (RuntimeException ignored) {
                // 忽略非流水格式
            }
        }
        return prefix + String.format("%03d", max + 1);
    }

    private Long currentUserId() {
        return UserContext.get() == null ? null : UserContext.get().getUserId();
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    // ---- PDF 绘制辅助 ----

    private static PDRectangle landscape() {
        return new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    }

    private float text(PDPageContentStream content, PDFont font, PDFont latin, float size, float x, float y,
                       String value) throws IOException {
        content.beginText();
        content.newLineAtOffset(x, y);
        drawRuns(content, runs(value, font, latin), size);
        content.endText();
        return y - size * 1.6f;
    }

    private float row(PDPageContentStream content, PDFont font, PDFont latin, float size, float x, float y,
                      float[] widths, String[] cells, boolean header) throws IOException {
        float rowHeight = size * 1.9f;
        float cursor = x;
        for (int i = 0; i < cells.length; i++) {
            String text = truncate(font, latin, size, cells[i], widths[i] - 4);
            content.beginText();
            content.newLineAtOffset(cursor + 2, y - size * 1.35f);
            drawRuns(content, runs(text, font, latin), size);
            content.endText();
            cursor += widths[i];
        }
        content.setLineWidth(0.4f);
        content.moveTo(x, y - rowHeight);
        content.lineTo(cursor, y - rowHeight);
        content.stroke();
        return y - rowHeight;
    }

    /** 按码点分段：CJK 走内置字体，ASCII/Latin-1 走 Helvetica（内置字体无拉丁字形）。 */
    private List<TextRun> runs(String value, PDFont font, PDFont latin) {
        List<TextRun> runs = new ArrayList<>();
        String text = value == null ? "" : value;
        StringBuilder current = new StringBuilder();
        PDFont currentFont = null;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            offset += Character.charCount(codePoint);
            boolean cjk = codePoint >= 0x2E80;
            boolean latinChar = codePoint <= 0x7E || (codePoint >= 0xA0 && codePoint <= 0xFF);
            PDFont target = cjk ? font : latin;
            String glyph = cjk || latinChar ? new String(Character.toChars(codePoint)) : "?";
            if (currentFont != null && currentFont != target) {
                runs.add(new TextRun(currentFont, current.toString()));
                current.setLength(0);
            }
            currentFont = target;
            current.append(glyph);
        }
        if (currentFont != null) {
            runs.add(new TextRun(currentFont, current.toString()));
        }
        return runs;
    }

    private void drawRuns(PDPageContentStream content, List<TextRun> runs, float size) throws IOException {
        for (TextRun run : runs) {
            content.setFont(run.font(), size);
            content.showText(run.text());
            content.newLineAtOffset(run.font().getStringWidth(run.text()) / 1000f * size, 0);
        }
    }

    private float widthOf(List<TextRun> runs, float size) throws IOException {
        float width = 0f;
        for (TextRun run : runs) {
            width += run.font().getStringWidth(run.text()) / 1000f * size;
        }
        return width;
    }

    private String truncate(PDFont font, PDFont latin, float size, String value, float maxWidth) throws IOException {
        String text = value == null ? "" : value;
        if (widthOf(runs(text, font, latin), size) <= maxWidth) {
            return text;
        }
        StringBuilder sb = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (widthOf(runs(sb.toString() + c, font, latin), size) > maxWidth - 8) {
                break;
            }
            sb.append(c);
        }
        return sb + "…";
    }

    private record TextRun(PDFont font, String text) {
    }
}
