package com.cl.controller;

import com.cl.service.EmailPreviewService;
import com.cl.service.EmailService;
import com.cl.utils.ResponseUtil;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/email-preview")
public class EmailPreviewController {

    // 负责保存、查询、删除待确认邮件草稿。
    private final EmailPreviewService emailPreviewService;
    // 负责把已确认的草稿真正发送到 SMTP 邮箱。
    private final EmailService emailService;

    /**
     * 构造邮件预览控制器。
     *
     * @param emailPreviewService 邮件预览草稿服务
     * @param emailService 邮件发送服务
     */
    public EmailPreviewController(EmailPreviewService emailPreviewService, EmailService emailService) {
        this.emailPreviewService = emailPreviewService;
        this.emailService = emailService;
    }

    /**
     * 查询最近一次仍有效的邮件预览。
     *
     * @return 找到时返回预览编号、收件人、主题、摘要和过期时间；否则返回 404
     */
    @GetMapping("/latest")
    public ResponseUtil latest() {
        // 前端聊天消息生成后会调用该接口，把最新预览编号挂到“确认发送/取消发送”按钮上。
        Optional<EmailPreviewService.PendingEmailDraft> pendingDraft = emailPreviewService.latest();
        if (pendingDraft.isEmpty()) {
            return new ResponseUtil(404, "not_found", "没有待确认的邮件预览，请重新生成预览。");
        }

        EmailPreviewService.PendingEmailDraft draft = pendingDraft.get();
        return new ResponseUtil(200, "success", Map.of(
                "previewId", draft.previewId(),
                "mailType", draft.mailType(),
                "to", draft.draft().to(),
                "subject", draft.draft().subject(),
                "summary", draft.summary(),
                "expiresAt", draft.expiresAt().toString()
        ));
    }

    /**
     * 确认发送指定或最近一次邮件预览。
     *
     * @param previewId 邮件预览编号，可为空；为空时默认确认最近一次预览
     * @return 发送成功或失败的统一响应
     */
    @PostMapping("/confirm")
    public ResponseUtil confirm(@RequestParam(required = false) String previewId) {
        // previewId 可为空；为空时服务层会按最近一次预览处理，方便页面按钮直接确认。
        Optional<EmailPreviewService.PendingEmailDraft> pendingDraft = emailPreviewService.find(previewId);
        if (pendingDraft.isEmpty()) {
            return new ResponseUtil(404, "not_found", "没有找到可确认发送的邮件预览，可能已经发送、取消或超过30分钟有效期。请重新生成预览。");
        }

        EmailPreviewService.PendingEmailDraft draft = pendingDraft.get();
        EmailService.SendResult result = emailService.sendEmailDraftWithResult(draft.draft());
        if (!result.success()) {
            return new ResponseUtil(500, "send_failed", String.format(
                    "邮件发送失败。预览编号：%s，收件人：%s。失败原因：%s",
                    draft.previewId(),
                    draft.draft().to(),
                    result.reason()
            ));
        }

        // 发送成功后立即删除草稿，避免同一封邮件被重复确认发送。
        emailPreviewService.remove(draft.previewId());
        return new ResponseUtil(200, "success", String.format(
                "邮件发送成功！预览编号：%s，收件人：%s，主题：%s",
                draft.previewId(),
                draft.draft().to(),
                draft.draft().subject()
        ));
    }

    /**
     * 取消指定或最近一次邮件预览。
     *
     * @param previewId 邮件预览编号，可为空；为空时默认取消最近一次预览
     * @return 取消结果的统一响应
     */
    @PostMapping("/cancel")
    public ResponseUtil cancel(@RequestParam(required = false) String previewId) {
        // 取消发送只删除内存草稿，不会触发 SMTP 发送。
        Optional<EmailPreviewService.PendingEmailDraft> pendingDraft = emailPreviewService.remove(previewId);
        if (pendingDraft.isEmpty()) {
            return new ResponseUtil(404, "not_found", "没有找到可取消的邮件预览，可能已经发送、取消或超过30分钟有效期。");
        }

        EmailPreviewService.PendingEmailDraft draft = pendingDraft.get();
        return new ResponseUtil(200, "success", String.format(
                "已取消邮件发送。预览编号：%s，收件人：%s，主题：%s",
                draft.previewId(),
                draft.draft().to(),
                draft.draft().subject()
        ));
    }
}
