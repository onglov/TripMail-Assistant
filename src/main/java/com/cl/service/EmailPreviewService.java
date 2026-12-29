package com.cl.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class EmailPreviewService {

    // 邮件预览只在内存中保存 30 分钟，避免用户很久之后误确认过期内容。
    private static final Duration DRAFT_TTL = Duration.ofMinutes(30);

    // 使用 ConcurrentHashMap 支持多个浏览器请求同时读写预览草稿。
    private final Map<String, PendingEmailDraft> drafts = new ConcurrentHashMap<>();
    // 记录最近一次生成的预览编号，用户不传 previewId 时默认操作最新预览。
    private volatile String latestPreviewId;

    /**
     * 待确认邮件草稿。
     * draft 保存真正发送所需的邮件内容；summary 保存前端展示给用户确认的摘要。
     */
    public record PendingEmailDraft(
            String previewId,
            String mailType,
            EmailService.EmailDraft draft,
            String summary,
            Instant createdAt,
            Instant expiresAt
    ) {
    }

    /**
     * 保存新的邮件预览，并返回可展示给用户的预览编号。
     */
    public PendingEmailDraft save(String mailType, EmailService.EmailDraft draft, String summary) {
        cleanupExpiredDrafts();

        String previewId = createPreviewId();
        Instant now = Instant.now();
        PendingEmailDraft pendingDraft = new PendingEmailDraft(
                previewId,
                mailType,
                draft,
                summary,
                now,
                now.plus(DRAFT_TTL)
        );
        drafts.put(previewId, pendingDraft);
        latestPreviewId = previewId;
        return pendingDraft;
    }

    /**
     * 按预览编号查询草稿；previewId 为空时自动回退到最近一次预览。
     */
    public Optional<PendingEmailDraft> find(String previewId) {
        cleanupExpiredDrafts();
        if (isBlank(previewId)) {
            previewId = latestPreviewId;
        }
        if (isBlank(previewId)) {
            return Optional.empty();
        }
        return Optional.ofNullable(drafts.get(previewId));
    }

    /**
     * 查询当前仍有效的最新预览，用于前端把后端生成的预览编号绑定到聊天消息。
     */
    public Optional<PendingEmailDraft> latest() {
        cleanupExpiredDrafts();
        if (!isBlank(latestPreviewId) && drafts.containsKey(latestPreviewId)) {
            return Optional.of(drafts.get(latestPreviewId));
        }
        return drafts.values().stream()
                .max(Comparator.comparing(PendingEmailDraft::createdAt));
    }

    /**
     * 删除草稿并返回被删除的内容；确认发送和取消发送都会调用这里完成状态清理。
     */
    public Optional<PendingEmailDraft> remove(String previewId) {
        cleanupExpiredDrafts();
        if (isBlank(previewId)) {
            previewId = latestPreviewId;
        }
        if (isBlank(previewId)) {
            return Optional.empty();
        }

        PendingEmailDraft removed = drafts.remove(previewId);
        if (previewId.equals(latestPreviewId)) {
            latestPreviewId = null;
        }
        return Optional.ofNullable(removed);
    }

    /**
     * 生成短邮件预览编号。
     *
     * @return 形如 PV-XXXXXXXX 的预览编号
     */
    private String createPreviewId() {
        // 取 UUID 前 8 位生成短编号，便于用户在聊天中识别和确认。
        return "PV-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    /**
     * 清理已过期的邮件草稿，并同步修正 latestPreviewId。
     */
    private void cleanupExpiredDrafts() {
        // 每次读写前顺手清理过期草稿，避免额外定时任务复杂度。
        Instant now = Instant.now();
        drafts.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
        if (latestPreviewId != null && !drafts.containsKey(latestPreviewId)) {
            latestPreviewId = null;
        }
    }

    /**
     * 判断字符串是否为空。
     *
     * @param value 待判断字符串
     * @return true 表示字符串为 null 或空白
     */
    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
