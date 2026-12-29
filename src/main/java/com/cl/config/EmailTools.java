package com.cl.config;

import com.cl.service.EmailService;
import com.cl.service.EmailPreviewService;
import com.cl.utils.JdbcUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 邮件发送工具类
 * 作为Spring AI的工具函数，实现邮件发送智能体功能
 * 流程：解析用户输入 -> 查询数据库获取邮箱 -> 发送邮件
 */
@Component
public class EmailTools {

    private static final Logger logger = LoggerFactory.getLogger(EmailTools.class);

    @Autowired
    private JdbcUtil jdbcUtil;

    @Autowired
    private EmailService emailService;

    @Autowired
    private GaodeTools gaodeTools;

    @Autowired
    private WeatherTools weatherTools;

    @Autowired
    private EmailPreviewService emailPreviewService;

    /**
     * 发送天气信息邮件给指定用户
     * 根据用户标识查询邮箱地址，并发送天气信息邮件
     *
     * @param userIdentifier 用户标识（用户名或用户ID）
     * @param cityName 城市名称
     * @param weatherInfo 天气信息描述
     * @param temperature 温度
     * @return 发送结果信息
     */
    @Tool(name = "sendWeatherEmailToUser", 
          description = "根据用户标识查询用户邮箱，并发送天气信息邮件。用户标识可以是用户名或用户ID。")
    public String sendWeatherEmailToUser(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier,
            @ToolParam(description = "城市名称") String cityName,
            @ToolParam(description = "天气信息描述") String weatherInfo,
            @ToolParam(description = "当前温度") String temperature) {
        
        try {
            logger.info("开始发送天气邮件，用户标识: {}, 城市: {}", userIdentifier, cityName);

            // 1. 查询用户邮箱
            String email = jdbcUtil.queryUserEmail(userIdentifier);
            
            if (email == null || email.isEmpty()) {
                String errorMsg = String.format("未找到用户 '%s' 的邮箱地址，请检查用户标识是否正确。", userIdentifier);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 2. 验证邮箱格式
            if (!emailService.validateEmail(email)) {
                String errorMsg = String.format("用户 '%s' 的邮箱地址格式不正确: %s", userIdentifier, email);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 3. 发送邮件
            EmailService.SendResult result = emailService.sendWeatherEmailWithResult(email, cityName, weatherInfo, temperature);
            
            if (result.success()) {
                String successMsg = String.format("邮件发送成功！已将 %s 的天气信息发送至邮箱: %s", cityName, email);
                logger.info(successMsg);
                return successMsg;
            } else {
                String errorMsg = String.format("邮件发送失败。目标邮箱: %s。失败原因: %s", email, result.reason());
                logger.error(errorMsg);
                return errorMsg;
            }

        } catch (Exception e) {
            String errorMsg = String.format("邮件发送过程中发生错误: %s", e.getMessage());
            logger.error(errorMsg, e);
            return errorMsg;
        }
    }

    /**
     * 发送自定义内容邮件给指定用户
     *
     * @param userIdentifier 用户标识
     * @param subject 邮件主题
     * @param content 邮件内容
     * @return 发送结果信息
     */
    @Tool(name = "sendCustomEmailToUser", 
          description = "根据用户标识查询用户邮箱，并发送自定义内容邮件。")
    public String sendCustomEmailToUser(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier,
            @ToolParam(description = "邮件主题") String subject,
            @ToolParam(description = "邮件内容") String content) {
        
        try {
            logger.info("开始发送自定义邮件，用户标识: {}, 主题: {}", userIdentifier, subject);

            // 1. 查询用户邮箱
            String email = jdbcUtil.queryUserEmail(userIdentifier);
            
            if (email == null || email.isEmpty()) {
                String errorMsg = String.format("未找到用户 '%s' 的邮箱地址，请检查用户标识是否正确。", userIdentifier);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 2. 验证邮箱格式
            if (!emailService.validateEmail(email)) {
                String errorMsg = String.format("用户 '%s' 的邮箱地址格式不正确: %s", userIdentifier, email);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 3. 发送邮件
            EmailService.SendResult result = emailService.sendSimpleEmailWithResult(email, subject, content);
            
            if (result.success()) {
                String successMsg = String.format("邮件发送成功！已将邮件发送至邮箱: %s", email);
                logger.info(successMsg);
                return successMsg;
            } else {
                String errorMsg = String.format("邮件发送失败。目标邮箱: %s。失败原因: %s", email, result.reason());
                logger.error(errorMsg);
                return errorMsg;
            }

        } catch (Exception e) {
            String errorMsg = String.format("邮件发送过程中发生错误: %s", e.getMessage());
            logger.error(errorMsg, e);
            return errorMsg;
        }
    }

    /**
     * 批量发送同一封自定义邮件给多个收件人。
     *
     * @param recipients 多个收件人，可以是用户名、用户 ID 或邮箱地址
     * @param subject 邮件主题
     * @param content 邮件正文
     * @return 批量发送统计结果和逐个收件人的处理明细
     */
    @Tool(name = "sendBatchCustomEmail",
          description = "批量发送同一封自定义邮件给多个用户标识或邮箱。recipients 可用逗号、顿号、分号、空格或换行分隔；用户标识会先查询数据库邮箱，邮箱地址会直接发送。")
    public String sendBatchCustomEmail(
            @ToolParam(description = "多个收件人，可以是用户名、用户ID或邮箱地址；用逗号、顿号、分号、空格或换行分隔") String recipients,
            @ToolParam(description = "邮件主题") String subject,
            @ToolParam(description = "邮件内容") String content) {

        if (isBlank(recipients) || isBlank(subject) || isBlank(content)) {
            // 批量发送必须具备完整三要素，避免把空主题或空正文发给多个用户。
            return "批量发送失败：收件人、邮件主题和邮件内容不能为空。";
        }

        // 将用户输入中的逗号、顿号、分号、空白统一拆分成收件人列表，并自动去重。
        List<String> recipientItems = splitRecipients(recipients);
        if (recipientItems.isEmpty()) {
            return "批量发送失败：没有解析到有效收件人。";
        }

        int successCount = 0;
        int failCount = 0;
        int skippedCount = 0;
        Set<String> sentEmails = new LinkedHashSet<>();
        StringBuilder details = new StringBuilder();

        for (String recipient : recipientItems) {
            // 每个收件人既可以是邮箱，也可以是 users 表中的用户名或用户 ID。
            String email = resolveRecipientEmail(recipient);
            if (isBlank(email)) {
                failCount++;
                details.append(String.format("失败：%s，原因：未找到用户邮箱或邮箱为空。\n", recipient));
                continue;
            }

            if (!emailService.validateEmail(email)) {
                failCount++;
                details.append(String.format("失败：%s，邮箱：%s，原因：邮箱格式不正确。\n", recipient, email));
                continue;
            }

            String normalizedEmail = email.trim().toLowerCase();
            if (sentEmails.contains(normalizedEmail)) {
                // 同一次批量发送中，同一邮箱只发送一次，避免用户别名重复导致重复收信。
                skippedCount++;
                details.append(String.format("跳过：%s，邮箱：%s，原因：该邮箱已在本次批量发送中处理。\n", recipient, email));
                continue;
            }

            EmailService.SendResult result = emailService.sendSimpleEmailWithResult(email, subject, content);
            if (result.success()) {
                successCount++;
                sentEmails.add(normalizedEmail);
                details.append(String.format("成功：%s -> %s\n", recipient, email));
            } else {
                failCount++;
                details.append(String.format("失败：%s -> %s，原因：%s\n", recipient, email, result.reason()));
            }
        }

        return String.format("""
                批量邮件发送完成。

                邮件主题：%s
                解析收件人：%d 个
                发送成功：%d 个
                发送失败：%d 个
                重复跳过：%d 个

                发送明细：
                %s
                """,
                subject,
                recipientItems.size(),
                successCount,
                failCount,
                skippedCount,
                details.toString().trim());
    }

    /**
     * 直接发送邮件到指定邮箱地址
     *
     * @param email 目标邮箱地址
     * @param subject 邮件主题
     * @param content 邮件内容
     * @return 发送结果信息
     */
    @Tool(name = "sendEmailDirectly", 
          description = "直接发送邮件到指定的邮箱地址，无需查询数据库。")
    public String sendEmailDirectly(
            @ToolParam(description = "目标邮箱地址") String email,
            @ToolParam(description = "邮件主题") String subject,
            @ToolParam(description = "邮件内容") String content) {
        
        try {
            logger.info("开始直接发送邮件，目标邮箱: {}, 主题: {}", email, subject);

            // 1. 验证邮箱格式
            if (!emailService.validateEmail(email)) {
                String errorMsg = String.format("邮箱地址格式不正确: %s", email);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 2. 发送邮件
            EmailService.SendResult result = emailService.sendSimpleEmailWithResult(email, subject, content);
            
            if (result.success()) {
                String successMsg = String.format("邮件发送成功！已发送至邮箱: %s", email);
                logger.info(successMsg);
                return successMsg;
            } else {
                String errorMsg = String.format("邮件发送失败。目标邮箱: %s。失败原因: %s", email, result.reason());
                logger.error(errorMsg);
                return errorMsg;
            }

        } catch (Exception e) {
            String errorMsg = String.format("邮件发送过程中发生错误: %s", e.getMessage());
            logger.error(errorMsg, e);
            return errorMsg;
        }
    }

    /**
     * 查询用户邮箱地址
     *
     * @param userIdentifier 用户标识
     * @return 用户邮箱地址信息
     */
    @Tool(name = "queryUserEmail", 
          description = "根据用户标识查询用户邮箱地址，不发送邮件。")
    public String queryUserEmail(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier) {
        
        try {
            logger.info("查询用户邮箱，用户标识: {}", userIdentifier);

            String email = jdbcUtil.queryUserEmail(userIdentifier);
            
            if (email == null || email.isEmpty()) {
                return String.format("未找到用户 '%s' 的邮箱地址。", userIdentifier);
            }

            return String.format("用户 '%s' 的邮箱地址是: %s", userIdentifier, email);

        } catch (Exception e) {
            logger.error("查询用户邮箱失败: {}", e.getMessage(), e);
            return String.format("查询用户邮箱失败: %s", e.getMessage());
        }
    }

    /**
     * 检查用户是否存在
     *
     * @param userIdentifier 用户标识
     * @return 用户存在状态信息
     */
    @Tool(name = "queryUserInfo",
          description = "根据用户标识查询数据库中的用户完整信息，包括用户名、用户ID、邮箱等字段，不发送邮件。")
    public String queryUserInfo(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier) {

        try {
            logger.info("查询用户完整信息，用户标识: {}", userIdentifier);

            Map<String, Object> userInfo = jdbcUtil.queryUserInfo(userIdentifier);
            if (userInfo == null || userInfo.isEmpty()) {
                return String.format("未找到用户 '%s' 的信息。", userIdentifier);
            }

            return String.format("用户 '%s' 的数据库信息: %s", userIdentifier, userInfo);

        } catch (Exception e) {
            logger.error("查询用户完整信息失败: {}", e.getMessage(), e);
            return String.format("查询用户完整信息失败: %s", e.getMessage());
        }
    }

    /**
     * 查询驾车路线并发送导航邮件给指定用户
     *
     * @param userIdentifier 用户标识
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @return 发送结果信息
     */
    @Tool(name = "sendNavigationEmailToUser",
          description = "根据用户标识查询用户邮箱，查询从起点到终点的驾车导航路线，并发送导航路线邮件。")
    public String sendNavigationEmailToUser(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier,
            @ToolParam(description = "起点名称、城市名、学校、商场、道路或完整地址") String originName,
            @ToolParam(description = "终点名称、城市名、学校、商场、道路或完整地址") String destinationName) {

        try {
            logger.info("开始发送导航邮件，用户标识: {}, 起点: {}, 终点: {}", userIdentifier, originName, destinationName);

            if (isBlank(userIdentifier) || isBlank(originName) || isBlank(destinationName)) {
                return "用户标识、起点和终点不能为空，请补充完整后再发送导航邮件。";
            }

            String email = jdbcUtil.queryUserEmail(userIdentifier);
            if (email == null || email.isEmpty()) {
                String errorMsg = String.format("未找到用户 '%s' 的邮箱地址，请检查用户标识是否正确。", userIdentifier);
                logger.warn(errorMsg);
                return errorMsg;
            }

            if (!emailService.validateEmail(email)) {
                String errorMsg = String.format("用户 '%s' 的邮箱地址格式不正确: %s", userIdentifier, email);
                logger.warn(errorMsg);
                return errorMsg;
            }

            String originLocation = gaodeTools.getcodeFunction(originName);
            if (isGaodeFailure(originLocation)) {
                String errorMsg = String.format("起点 '%s' 解析失败：%s", originName, originLocation);
                logger.warn(errorMsg);
                return errorMsg;
            }

            String destinationLocation = gaodeTools.getcodeFunction(destinationName);
            if (isGaodeFailure(destinationLocation)) {
                String errorMsg = String.format("终点 '%s' 解析失败：%s", destinationName, destinationLocation);
                logger.warn(errorMsg);
                return errorMsg;
            }

            GaodeTools.DrivingRouteResult routeResult = gaodeTools.drivingRouteDetailFunction(originLocation, destinationLocation);
            if (!routeResult.success() || isGaodeFailure(routeResult.routeInfo())) {
                String errorMsg = String.format("路线规划失败：%s", routeResult.routeInfo());
                logger.warn(errorMsg);
                return errorMsg;
            }

            EmailService.SendResult result = emailService.sendRouteEmailWithResult(
                    email,
                    originName,
                    destinationName,
                    routeResult.routeInfo(),
                    routeResult.staticMapUrl()
            );

            if (result.success()) {
                String successMsg = String.format("导航邮件发送成功！已将从 %s 到 %s 的驾车路线发送至邮箱: %s", originName, destinationName, email);
                logger.info(successMsg);
                return successMsg;
            } else {
                String errorMsg = String.format("导航邮件发送失败。目标邮箱: %s。失败原因: %s", email, result.reason());
                logger.error(errorMsg);
                return errorMsg;
            }

        } catch (Exception e) {
            String errorMsg = String.format("导航邮件发送过程中发生错误: %s", e.getMessage());
            logger.error(errorMsg, e);
            return errorMsg;
        }
    }

    /**
     * 生成一键出行提醒邮件预览
     * 包含路线地图、文字导航、目的地天气和出行建议；确认后才真正发送
     *
     * @param userIdentifier 用户标识
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @return 发送结果信息
     */
    @Tool(name = "sendTripReminderEmailToUser",
          description = "根据用户标识查询邮箱，查询从起点到终点的驾车路线和目的地天气，生成包含地图、导航文字、天气和出行建议的综合出行提醒邮件预览。此工具只生成预览，不会真正发送。")
    public String sendTripReminderEmailToUser(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier,
            @ToolParam(description = "起点名称、城市名、学校、商场、道路或完整地址") String originName,
            @ToolParam(description = "终点名称、城市名、学校、商场、道路或完整地址") String destinationName) {
        return generateTripReminderPreview(userIdentifier, originName, destinationName);
    }

    /**
     * 生成一键出行提醒邮件预览，不直接发送邮件。
     *
     * @param userIdentifier 用户名或用户 ID
     * @param originName 起点名称或详细地址
     * @param destinationName 终点名称或详细地址
     * @return 预览生成结果；成功时包含预览编号、收件人、主题和摘要
     */
    private String generateTripReminderPreview(String userIdentifier, String originName, String destinationName) {
        try {
            logger.info("开始生成一键出行提醒邮件预览，用户标识: {}, 起点: {}, 终点: {}", userIdentifier, originName, destinationName);

            if (isBlank(userIdentifier) || isBlank(originName) || isBlank(destinationName)) {
                // 复合出行提醒必须先拿到用户、起点和终点，否则后续邮箱、路线、天气都无法可靠生成。
                return "用户标识、起点和终点不能为空，请补充完整后再发送出行提醒邮件。";
            }

            // 第一步：从数据库中解析用户标识，拿到最终收件邮箱。
            String email = jdbcUtil.queryUserEmail(userIdentifier);
            if (email == null || email.isEmpty()) {
                String errorMsg = String.format("未找到用户 '%s' 的邮箱地址，请检查用户标识是否正确。", userIdentifier);
                logger.warn(errorMsg);
                return errorMsg;
            }

            if (!emailService.validateEmail(email)) {
                String errorMsg = String.format("用户 '%s' 的邮箱地址格式不正确: %s", userIdentifier, email);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 第二步：起点和终点都需要先转成高德要求的“经度,纬度”坐标。
            String originLocation = gaodeTools.getcodeFunction(originName);
            if (isGaodeFailure(originLocation)) {
                String errorMsg = String.format("起点 '%s' 解析失败：%s", originName, originLocation);
                logger.warn(errorMsg);
                return errorMsg;
            }

            String destinationLocation = gaodeTools.getcodeFunction(destinationName);
            if (isGaodeFailure(destinationLocation)) {
                String errorMsg = String.format("终点 '%s' 解析失败：%s", destinationName, destinationLocation);
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 第三步：用坐标规划驾车路线，并生成后续邮件可展示的地图 URL。
            GaodeTools.DrivingRouteResult routeResult = gaodeTools.drivingRouteDetailFunction(originLocation, destinationLocation);
            if (!routeResult.success() || isGaodeFailure(routeResult.routeInfo())) {
                String errorMsg = String.format("路线规划失败：%s", routeResult.routeInfo());
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 第四步：从终点名称中推断天气城市，再查询目的地实时天气。
            String weatherCity = inferWeatherCity(destinationName);
            WeatherTools.WeatherResult weatherResult = weatherTools.weatherDetailFunction(weatherCity);
            if (!weatherResult.success()) {
                String errorMsg = String.format("目的地天气查询失败：%s。请尽量在终点中包含城市名称，例如“乐山市万达广场”。", weatherResult.message());
                logger.warn(errorMsg);
                return errorMsg;
            }

            // 第五步：组装邮件草稿，但只保存预览，不在这里真正发送。
            String tripAdvice = buildTripAdvice(routeResult.routeInfo(), weatherResult.weatherInfo(), weatherResult.temperature());
            EmailService.EmailDraft draft = emailService.buildTripReminderEmailDraft(
                    email,
                    originName,
                    destinationName,
                    routeResult.routeInfo(),
                    routeResult.staticMapUrl(),
                    weatherResult.cityName(),
                    weatherResult.weatherInfo(),
                    weatherResult.temperature(),
                    tripAdvice
            );
            String summary = buildTripPreviewSummary(originName, destinationName,
                    weatherResult.cityName(), weatherResult.weatherInfo(), weatherResult.temperature(), tripAdvice);
            // 将草稿保存到内存预览池，等待用户点击确认后再由 EmailPreviewController 发送。
            EmailPreviewService.PendingEmailDraft pendingDraft = emailPreviewService.save("出行提醒", draft, summary);

            return String.format("""
                    已生成出行提醒邮件预览，尚未发送。

                    预览编号：%s
                    收件人：%s
                    邮件主题：%s

                    %s
                    """,
                    pendingDraft.previewId(),
                    email,
                    draft.subject(),
                    summary);

        } catch (Exception e) {
            String errorMsg = String.format("出行提醒邮件预览生成过程中发生错误: %s", e.getMessage());
            logger.error(errorMsg, e);
            return errorMsg;
        }
    }

    /**
     * 确认发送当前待确认的邮件预览。
     *
     * @param previewId 邮件预览编号，可为空；为空时确认最近一次预览
     * @return 邮件发送结果说明
     */
    @Tool(name = "confirmPendingEmail",
          description = "确认发送最近一次或指定预览编号的待发送邮件。用户明确确认发送后才能调用。")
    public String confirmPendingEmail(
            @ToolParam(description = "邮件预览编号，可为空；为空时确认最近一次预览") String previewId) {

        // 文本确认入口：模型识别到用户明确确认时调用，逻辑和页面确认按钮保持一致。
        Optional<EmailPreviewService.PendingEmailDraft> pendingDraft = emailPreviewService.find(previewId);
        if (pendingDraft.isEmpty()) {
            return "没有找到可确认发送的邮件预览，可能已经发送、取消或超过30分钟有效期。请重新生成预览。";
        }

        EmailPreviewService.PendingEmailDraft draft = pendingDraft.get();
        EmailService.SendResult result = emailService.sendEmailDraftWithResult(draft.draft());
        if (result.success()) {
            emailPreviewService.remove(draft.previewId());
            return String.format("邮件发送成功！预览编号：%s，收件人：%s，主题：%s",
                    draft.previewId(), draft.draft().to(), draft.draft().subject());
        }
        return String.format("邮件发送失败。预览编号：%s，收件人：%s。失败原因：%s",
                draft.previewId(), draft.draft().to(), result.reason());
    }

    /**
     * 取消当前待确认的邮件预览。
     *
     * @param previewId 邮件预览编号，可为空；为空时取消最近一次预览
     * @return 取消结果说明
     */
    @Tool(name = "cancelPendingEmail",
          description = "取消最近一次或指定预览编号的待发送邮件。")
    public String cancelPendingEmail(
            @ToolParam(description = "邮件预览编号，可为空；为空时取消最近一次预览") String previewId) {

        // 文本取消入口：只移除待发送草稿，不会触发邮件发送。
        Optional<EmailPreviewService.PendingEmailDraft> pendingDraft = emailPreviewService.remove(previewId);
        if (pendingDraft.isEmpty()) {
            return "没有找到可取消的邮件预览，可能已经发送、取消或超过30分钟有效期。";
        }

        EmailPreviewService.PendingEmailDraft draft = pendingDraft.get();
        return String.format("已取消邮件发送。预览编号：%s，收件人：%s，主题：%s",
                draft.previewId(), draft.draft().to(), draft.draft().subject());
    }

    /**
     * 统计 users 表中的用户总数。
     *
     * @return 用户总数文本；异常时返回失败原因
     */
    @Tool(name = "countUsers",
          description = "统计数据库 users 表中的用户总数。")
    public String countUsers() {

        try {
            logger.info("统计用户总数");
            int count = jdbcUtil.countUsers();
            return String.format("当前数据库 users 表中共有 %d 个用户。", count);

        } catch (Exception e) {
            logger.error("统计用户总数失败: {}", e.getMessage(), e);
            return String.format("统计用户总数失败: %s", e.getMessage());
        }
    }

    /**
     * 检查指定用户是否存在于 users 表。
     *
     * @param userIdentifier 用户名或用户 ID
     * @return 用户是否存在的说明文本
     */
    @Tool(name = "checkUserExists", 
          description = "检查指定用户标识的用户是否存在于数据库中。")
    public String checkUserExists(
            @ToolParam(description = "用户标识，可以是用户名或用户ID") String userIdentifier) {
        
        try {
            logger.info("检查用户是否存在，用户标识: {}", userIdentifier);

            boolean exists = jdbcUtil.userExists(userIdentifier);
            
            if (exists) {
                return String.format("用户 '%s' 存在于系统中。", userIdentifier);
            } else {
                return String.format("用户 '%s' 不存在于系统中，请检查用户标识是否正确。", userIdentifier);
            }

        } catch (Exception e) {
            logger.error("检查用户是否存在失败: {}", e.getMessage(), e);
            return String.format("检查用户失败: %s", e.getMessage());
        }
    }

    /**
     * 判断字符串是否为 null 或去除首尾空白后为空。
     *
     * @param value 待判断字符串
     * @return true 表示字符串没有有效内容
     */
    private boolean isBlank(String value) {
        // 统一空值判断，减少各工具方法重复写 null 和 trim 检查。
        return value == null || value.trim().isEmpty();
    }

    /**
     * 将批量收件人文本拆分为去重后的收件人列表。
     *
     * @param recipients 用户输入的收件人文本
     * @return 保持原始顺序的收件人列表
     */
    private List<String> splitRecipients(String recipients) {
        // LinkedHashSet 既能去重，又能保持用户输入的发送顺序。
        Set<String> uniqueRecipients = new LinkedHashSet<>();
        if (recipients == null) {
            return new ArrayList<>();
        }

        String normalized = recipients
                .replace("，", ",")
                .replace("；", ",")
                .replace("、", ",")
                .replace(";", ",");
        for (String item : normalized.split("[,\\s]+")) {
            if (!isBlank(item)) {
                uniqueRecipients.add(item.trim());
            }
        }
        return new ArrayList<>(uniqueRecipients);
    }

    /**
     * 将单个收件人标识解析为邮箱地址。
     *
     * @param recipient 用户名、用户 ID 或邮箱地址
     * @return 解析出的邮箱地址；无法解析时返回空字符串
     */
    private String resolveRecipientEmail(String recipient) {
        // 如果输入本身就是邮箱则直接使用，否则去数据库按用户名或用户 ID 查询。
        if (isBlank(recipient)) {
            return "";
        }

        String target = recipient.trim();
        if (emailService.validateEmail(target)) {
            return target;
        }
        return jdbcUtil.queryUserEmail(target);
    }

    /**
     * 判断高德工具返回值是否表示失败。
     *
     * @param value 高德工具返回的文本
     * @return true 表示返回值为空或包含常见失败关键词
     */
    private boolean isGaodeFailure(String value) {
        // 高德工具当前以中文字符串返回错误，这里集中识别常见失败文本。
        if (isBlank(value)) {
            return true;
        }
        return value.contains("失败") || value.contains("未找到") || value.contains("INVALID") || value.contains("UNKNOWN");
    }

    /**
     * 从终点名称中推断适合天气接口查询的城市名。
     *
     * @param destinationName 用户输入的终点名称或详细地址
     * @return 推断出的城市/县名称；无法截取时返回原始文本
     */
    private String inferWeatherCity(String destinationName) {
        // 天气接口通常按城市查询；终点是详细地址时，优先截取“市”前面的城市名。
        if (isBlank(destinationName)) {
            return "";
        }

        String text = destinationName.trim();
        int cityIndex = text.indexOf("市");
        if (cityIndex > 0) {
            String city = text.substring(0, cityIndex);
            int provinceIndex = Math.max(city.lastIndexOf("省"), city.lastIndexOf("区"));
            if (provinceIndex >= 0 && provinceIndex < city.length() - 1) {
                city = city.substring(provinceIndex + 1);
            }
            return city;
        }

        int countyIndex = text.indexOf("县");
        if (countyIndex > 0) {
            return text.substring(0, countyIndex);
        }

        return text;
    }

    /**
     * 根据路线、天气和温度生成出行建议。
     *
     * @param routeInfo 高德路线规划文本
     * @param weatherInfo 目的地天气描述
     * @param temperature 目的地温度
     * @return 可放入邮件正文和预览摘要的出行建议文本
     */
    private String buildTripAdvice(String routeInfo, String weatherInfo, String temperature) {
        // 根据路线文本、天气现象和温度生成可直接放进邮件的出行建议。
        StringBuilder advice = new StringBuilder();
        advice.append("建议出发前再次确认实时路况，并为停车、红绿灯和临时交通管制预留弹性时间。");

        if (!isBlank(routeInfo) && routeInfo.contains("预计耗时")) {
            advice.append("邮件中的预计耗时可作为行程安排参考，但不要作为唯一依据。");
        }

        String weather = weatherInfo == null ? "" : weatherInfo;
        if (weather.contains("雨") || weather.contains("雪") || weather.contains("雷") || weather.contains("雾")) {
            advice.append("目的地天气可能影响视线或道路条件，建议适当提前出发，降低车速并注意安全距离。");
        } else if (weather.contains("晴")) {
            advice.append("天气条件较适合出行，仍建议注意防晒和车内通风。");
        } else {
            advice.append("请结合目的地实时天气准备雨具、防晒或保暖用品。");
        }

        try {
            int temp = Integer.parseInt(temperature);
            if (temp >= 30) {
                advice.append("当前温度较高，建议携带饮用水，避免长时间暴晒。");
            } else if (temp <= 8) {
                advice.append("当前温度较低，建议注意保暖，并提前检查车辆状态。");
            }
        } catch (NumberFormatException ignored) {
            advice.append("温度数据请以邮件中的实时接口结果为准。");
        }

        return advice.toString();
    }

    /**
     * 构建一键出行提醒邮件的 Markdown 预览摘要。
     *
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param weatherCity 天气查询城市
     * @param weatherInfo 天气描述
     * @param temperature 温度
     * @param tripAdvice 出行建议
     * @return Markdown 格式的邮件预览摘要
     */
    private String buildTripPreviewSummary(String originName, String destinationName,
                                           String weatherCity, String weatherInfo, String temperature, String tripAdvice) {
        // 预览摘要使用 Markdown，前端会通过 marked + DOMPurify 渲染为安全 HTML。
        return String.format("""
                ## 邮件内容预览

                **一键出行提醒**

                **路线**：%s → %s

                **目的地天气**：%s · %s · %s℃

                **出行建议**：%s

                **正文结构**
                1. 行程概览：起点、终点和出行主题
                2. 天气与建议：目的地天气、温度和出行提示
                3. 路线地图：展示起点到终点的静态地图
                4. 文字导航：展示高德路线规划明细
                """,
                originName,
                destinationName,
                weatherCity,
                weatherInfo,
                temperature,
                tripAdvice);
    }
}
