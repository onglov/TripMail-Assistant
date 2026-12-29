package com.cl.service;

import java.time.Duration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmailWorkflowTest {
    private final EmailPreviewService previews = new EmailPreviewService();
    private final EmailService mail = new EmailService();
    private final EmailService.EmailDraft draft =
            new EmailService.EmailDraft("lin@example.com", "行程提醒", "<p>测试</p>", "");

    private EmailPreviewService.PendingEmailDraft save() {
        return previews.save("出行提醒", draft, "乐山站至乐山大佛");
    }

    @Test void emptyQueueHasNoPreview() {
        assertTrue(previews.latest().isEmpty());
        assertTrue(previews.find(null).isEmpty());
    }

    @Test void assignsThirtyMinuteLifetime() {
        var item = save();
        assertEquals(Duration.ofMinutes(30), Duration.between(item.createdAt(), item.expiresAt()));
        assertEquals(draft, previews.find(item.previewId()).orElseThrow().draft());
    }

    @Test void blankIdSelectsMostRecentDraft() {
        var first = save();
        var second = save();
        assertNotEquals(first.previewId(), second.previewId());
        assertEquals(second, previews.find(" ").orElseThrow());
        assertEquals(first, previews.find(first.previewId()).orElseThrow());
    }

    @Test void cancellationConsumesOnlyTheSelectedDraft() {
        var first = save();
        var second = save();
        assertEquals(first, previews.remove(first.previewId()).orElseThrow());
        assertTrue(previews.remove(first.previewId()).isEmpty());
        assertEquals(second, previews.latest().orElseThrow());
    }

    @Test void unknownIdDoesNotResolveToLatest() {
        save();
        assertTrue(previews.find("unknown").isEmpty());
        assertTrue(previews.remove("unknown").isEmpty());
    }

    @Test void realDeliveryIsOffByDefault() {
        assertFalse(mail.sendEmailDraftWithResult(draft).success());
        assertFalse(mail.sendSimpleEmailWithResult(draft.to(), "测试", "内容").success());
        assertFalse(mail.sendHtmlEmailWithResult(draft.to(), "测试", "<p>内容</p>").success());
        assertFalse(mail.sendRouteEmailWithResult(draft.to(), "甲", "乙", "示例", "").success());
    }
}
