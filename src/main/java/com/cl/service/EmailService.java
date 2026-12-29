package com.cl.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/**
 * 邮件发送服务类
 * 支持SMTP协议，包含邮件服务器配置、认证等必要组件
 */
@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);
    // 下载高德静态地图图片时复用 HTTP 客户端。
    private static final HttpClient HTTP_CLIENT = HttpClient.newHttpClient();
    // HTML 邮件中内嵌路线图的 Content-ID，模板中的 cid:routeMap 会引用该图片。
    private static final String ROUTE_MAP_CONTENT_ID = "routeMap";

    /**
     * 邮件发送结果。
     * success 为 false 时，reason 会携带异常类型和关键错误信息，方便前端展示。
     */
    public record SendResult(boolean success, String reason) {
    }

    /**
     * 待发送邮件草稿。
     * inlineMapUrl 为空时发送普通 HTML 邮件；非空时会先下载图片并内嵌到邮件中。
     */
    public record EmailDraft(String to, String subject, String htmlContent, String inlineMapUrl) {
    }

    @Autowired
    private JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    // 发件邮箱来自配置文件，与 SMTP 登录账号保持一致。
    private String fromEmail;

    @Value("${tripmail.mail.enabled:false}")
    private boolean deliveryEnabled;

    /**
     * 发送简单文本邮件
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param content 邮件内容
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendSimpleEmail(String to, String subject, String content) {
        return sendSimpleEmailWithResult(to, subject, content).success();
    }

    /**
     * 发送简单文本邮件，并返回详细发送结果。
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param content 纯文本邮件内容
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendSimpleEmailWithResult(String to, String subject, String content) {
        if (!deliveryEnabled) return new SendResult(false, "真实邮件发送已关闭，请在本机显式启用。");
        try {
            logger.info("开始发送简单邮件，收件人: {}, 主题: {}", to, subject);

            // SimpleMailMessage 适合纯文本邮件，不支持 HTML 和内嵌图片。
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromEmail);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(content);

            mailSender.send(message);

            logger.info("邮件发送成功，收件人: {}", to);
            return successResult();

        } catch (Exception e) {
            logger.error("邮件发送失败，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 发送HTML格式邮件
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param htmlContent HTML格式的邮件内容
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendHtmlEmail(String to, String subject, String htmlContent) {
        return sendHtmlEmailWithResult(to, subject, htmlContent).success();
    }

    /**
     * 发送 HTML 邮件，并返回详细发送结果。
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param htmlContent HTML 邮件正文
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendHtmlEmailWithResult(String to, String subject, String htmlContent) {
        if (!deliveryEnabled) return new SendResult(false, "真实邮件发送已关闭，请在本机显式启用。");
        try {
            logger.info("开始发送HTML邮件，收件人: {}, 主题: {}", to, subject);

            // MimeMessageHelper 第二个参数为 true，表示允许 multipart，后续可扩展附件或内嵌资源。
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true); // true表示HTML格式

            mailSender.send(mimeMessage);

            logger.info("HTML邮件发送成功，收件人: {}", to);
            return successResult();

        } catch (MessagingException e) {
            logger.error("HTML邮件发送失败，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        } catch (Exception e) {
            logger.error("邮件发送异常，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 发送天气信息邮件
     * 使用HTML模板格式发送天气信息
     *
     * @param to 收件人邮箱
     * @param cityName 城市名称
     * @param weatherInfo 天气信息
     * @param temperature 温度
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendWeatherEmail(String to, String cityName, String weatherInfo, String temperature) {
        return sendWeatherEmailWithResult(to, cityName, weatherInfo, temperature).success();
    }

    /**
     * 发送天气提醒邮件，并返回详细发送结果。
     *
     * @param to 收件人邮箱
     * @param cityName 城市名称
     * @param weatherInfo 天气描述
     * @param temperature 当前温度
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendWeatherEmailWithResult(String to, String cityName, String weatherInfo, String temperature) {
        try {
            logger.info("开始发送天气邮件，收件人: {}, 城市: {}", to, cityName);

            // 邮件主题和正文都由实时天气结果生成，避免用户收到泛化模板。
            String subject = String.format("【天气提醒】%s 天气预报", cityName);

            String htmlContent = generateWeatherEmailTemplate(cityName, weatherInfo, temperature);

            return sendHtmlEmailWithResult(to, subject, htmlContent);

        } catch (Exception e) {
            logger.error("天气邮件发送失败，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 发送驾车导航路线邮件
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 导航路线信息
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendRouteEmail(String to, String originName, String destinationName, String routeInfo) {
        return sendRouteEmailWithResult(to, originName, destinationName, routeInfo).success();
    }

    /**
     * 发送不带静态地图的驾车路线邮件。
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendRouteEmailWithResult(String to, String originName, String destinationName, String routeInfo) {
        if (!deliveryEnabled) return new SendResult(false, "真实邮件发送已关闭，请在本机显式启用。");
        return sendRouteEmailWithResult(to, originName, destinationName, routeInfo, "");
    }

    /**
     * 发送可能带静态地图的驾车路线邮件。
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @param staticMapUrl 高德静态地图 URL，可为空
     * @return true 表示发送成功，false 表示发送失败
     */
    public boolean sendRouteEmail(String to, String originName, String destinationName, String routeInfo, String staticMapUrl) {
        return sendRouteEmailWithResult(to, originName, destinationName, routeInfo, staticMapUrl).success();
    }

    /**
     * 发送可能带静态地图的驾车路线邮件，并返回详细发送结果。
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @param staticMapUrl 高德静态地图 URL，可为空
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendRouteEmailWithResult(String to, String originName, String destinationName, String routeInfo, String staticMapUrl) {
        if (!deliveryEnabled) return new SendResult(false, "真实邮件发送已关闭，请在本机显式启用。");
        try {
            logger.info("开始发送导航路线邮件，收件人: {}, 起点: {}, 终点: {}", to, originName, destinationName);

            String subject = String.format("【导航路线】%s 到 %s", originName, destinationName);
            String htmlContent = generateRouteEmailTemplate(originName, destinationName, routeInfo, hasText(staticMapUrl) ? ROUTE_MAP_CONTENT_ID : "");

            if (!hasText(staticMapUrl)) {
                // 没有地图 URL 时降级为纯 HTML 文字导航邮件，保证路线文本仍能送达。
                return sendHtmlEmailWithResult(to, subject, htmlContent);
            }

            // 有地图 URL 时先下载图片字节，再通过 cid 嵌入 HTML 邮件，避免收件端屏蔽外链图片。
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            helper.addInline(ROUTE_MAP_CONTENT_ID, new ByteArrayResource(fetchStaticMapBytes(staticMapUrl)), "image/png");

            mailSender.send(mimeMessage);

            logger.info("导航路线邮件发送成功，收件人: {}", to);
            return successResult();

        } catch (Exception e) {
            logger.error("导航路线邮件发送失败，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 发送一键出行提醒邮件
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 导航路线信息
     * @param staticMapUrl 静态地图图片地址
     * @param weatherCity 天气查询城市
     * @param weatherInfo 天气信息
     * @param temperature 温度
     * @param tripAdvice 出行建议
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendTripReminderEmail(String to, String originName, String destinationName, String routeInfo,
                                         String staticMapUrl, String weatherCity, String weatherInfo,
                                         String temperature, String tripAdvice) {
        return sendTripReminderEmailWithResult(to, originName, destinationName, routeInfo, staticMapUrl,
                weatherCity, weatherInfo, temperature, tripAdvice).success();
    }

    /**
     * 发送一键出行提醒邮件，并返回详细发送结果。
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @param staticMapUrl 高德静态地图 URL，可为空
     * @param weatherCity 天气城市
     * @param weatherInfo 天气描述
     * @param temperature 温度
     * @param tripAdvice 出行建议
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendTripReminderEmailWithResult(String to, String originName, String destinationName, String routeInfo,
                                                     String staticMapUrl, String weatherCity, String weatherInfo,
                                                     String temperature, String tripAdvice) {
        try {
            logger.info("开始发送一键出行提醒邮件，收件人: {}, 起点: {}, 终点: {}, 天气城市: {}",
                    to, originName, destinationName, weatherCity);

            EmailDraft draft = buildTripReminderEmailDraft(to, originName, destinationName, routeInfo,
                    staticMapUrl, weatherCity, weatherInfo, temperature, tripAdvice);
            return sendEmailDraftWithResult(draft);

        } catch (Exception e) {
            logger.error("一键出行提醒邮件发送失败，收件人: {}，错误: {}", to, e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 构建一键出行提醒邮件草稿，供预览确认流程复用。
     *
     * @param to 收件人邮箱
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @param staticMapUrl 高德静态地图 URL，可为空
     * @param weatherCity 天气城市
     * @param weatherInfo 天气描述
     * @param temperature 温度
     * @param tripAdvice 出行建议
     * @return 可保存到预览池或直接发送的邮件草稿
     */
    public EmailDraft buildTripReminderEmailDraft(String to, String originName, String destinationName, String routeInfo,
                                                 String staticMapUrl, String weatherCity, String weatherInfo,
                                                 String temperature, String tripAdvice) {
        // 这里只构建草稿，不发送；预览确认流程依赖该方法复用同一份邮件内容。
        String subject = String.format("【出行提醒】%s 到 %s", originName, destinationName);
        String htmlContent = generateTripReminderEmailTemplate(
                originName,
                destinationName,
                routeInfo,
                hasText(staticMapUrl) ? ROUTE_MAP_CONTENT_ID : "",
                weatherCity,
                weatherInfo,
                temperature,
                tripAdvice
        );
        return new EmailDraft(to, subject, htmlContent, staticMapUrl);
    }

    /**
     * 按邮件草稿发送邮件。
     *
     * @param draft 邮件草稿，包含收件人、主题、HTML 正文和可选地图 URL
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendEmailDraftWithResult(EmailDraft draft) {
        if (!deliveryEnabled) return new SendResult(false, "真实邮件发送已关闭，请在本机显式启用。");
        try {
            logger.info("开始按草稿发送邮件，收件人: {}, 主题: {}", draft.to(), draft.subject());

            if (!hasText(draft.inlineMapUrl())) {
                // 草稿没有内嵌地图时，直接按普通 HTML 邮件发送。
                return sendHtmlEmailWithResult(draft.to(), draft.subject(), draft.htmlContent());
            }

            // 草稿包含地图 URL 时，发送前下载地图并以内联资源方式放入邮件。
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            helper.setFrom(fromEmail);
            helper.setTo(draft.to());
            helper.setSubject(draft.subject());
            helper.setText(draft.htmlContent(), true);
            helper.addInline(ROUTE_MAP_CONTENT_ID, new ByteArrayResource(fetchStaticMapBytes(draft.inlineMapUrl())), "image/png");

            mailSender.send(mimeMessage);

            logger.info("草稿邮件发送成功，收件人: {}", draft.to());
            return successResult();

        } catch (Exception e) {
            logger.error("草稿邮件发送失败，收件人: {}，错误: {}", draft.to(), e.getMessage(), e);
            return failureResult(e);
        }
    }

    /**
     * 发送自定义内容邮件
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param content 邮件内容
     * @param isHtml 是否为HTML格式
     * @return true表示发送成功，false表示发送失败
     */
    public boolean sendEmail(String to, String subject, String content, boolean isHtml) {
        return sendEmailWithResult(to, subject, content, isHtml).success();
    }

    /**
     * 根据 isHtml 参数选择纯文本或 HTML 邮件发送方式。
     *
     * @param to 收件人邮箱
     * @param subject 邮件主题
     * @param content 邮件正文
     * @param isHtml true 表示按 HTML 邮件发送，false 表示按纯文本发送
     * @return SendResult，包含成功状态和失败原因
     */
    public SendResult sendEmailWithResult(String to, String subject, String content, boolean isHtml) {
        if (isHtml) {
            return sendHtmlEmailWithResult(to, subject, content);
        } else {
            return sendSimpleEmailWithResult(to, subject, content);
        }
    }

    /**
     * 构建统一的邮件发送成功结果。
     *
     * @return success 为 true 的 SendResult
     */
    private SendResult successResult() {
        // 成功结果统一使用空 reason，调用方只需要检查 success。
        return new SendResult(true, "");
    }

    /**
     * 将异常转换为统一的邮件发送失败结果。
     *
     * @param e 邮件发送或模板处理过程中捕获的异常
     * @return success 为 false 且包含失败原因的 SendResult
     */
    private SendResult failureResult(Exception e) {
        // 把异常类名拼进 reason，方便定位是 SMTP、网络还是模板相关问题。
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        } else {
            message = e.getClass().getSimpleName() + ": " + message;
        }
        return new SendResult(false, message);
    }

    /**
     * 生成天气邮件HTML模板
     *
     * @param cityName 城市名称
     * @param weatherInfo 天气信息
     * @param temperature 温度
     * @return HTML格式的邮件内容
     */
    private String generateWeatherEmailTemplate(String cityName, String weatherInfo, String temperature) {
        // 进入模板前先兜底和转义，防止空值或特殊字符破坏 HTML。
        String cityText = defaultIfBlank(cityName, "当前城市");
        String weatherText = defaultIfBlank(weatherInfo, "暂无天气数据");
        String temperatureText = formatTemperatureText(temperature);
        String safeCityName = escapeHtml(cityText);
        String safeWeatherInfo = escapeHtml(weatherText);
        String safeTemperature = escapeHtml(temperatureText);
        String safeWeatherAdvice = escapeHtml(buildWeatherAdvice(weatherText, temperatureText));

        String bodyContent = """
            <div class="summary-card">
                <div class="summary-label">当前城市</div>
                <div class="summary-title">%s</div>
                <div class="summary-subtitle">已为你整理当前天气、温度和出行注意事项。</div>
            </div>
            <table role="presentation" class="metric-table">
                <tr>
                    <td class="metric-cell">
                        <div class="metric-card">
                            <div class="metric-label">天气状况</div>
                            <div class="metric-value">%s</div>
                        </div>
                    </td>
                    <td class="metric-cell">
                        <div class="metric-card metric-card-accent">
                            <div class="metric-label">当前温度</div>
                            <div class="temperature-value">%s</div>
                        </div>
                    </td>
                </tr>
            </table>
            <div class="section-card">
                <div class="section-head">
                    <span class="section-kicker">TRAVEL NOTE</span>
                    <h2>天气提醒</h2>
                </div>
                <div class="advice-box">%s</div>
            </div>
            """.formatted(safeCityName, safeWeatherInfo, safeTemperature, safeWeatherAdvice);

        return buildEmailPage(
                "天气提醒",
                "weather",
                "WEATHER BRIEFING",
                safeCityName + " 天气提醒",
                "出门前快速确认天气状态，减少临时变更带来的影响。",
                bodyContent,
                "天气数据来自实时接口查询结果，请以当地气象与实际出行环境为准。"
        );
    }

    /**
     * 生成驾车导航路线邮件HTML模板
     *
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 导航路线信息
     * @return HTML格式的邮件内容
     */
    private String generateRouteEmailTemplate(String originName, String destinationName, String routeInfo, String mapContentId) {
        // 路线邮件同时展示起终点、地图和文字导航；地图缺失时展示空状态说明。
        String safeOrigin = escapeHtml(defaultIfBlank(originName, "起点"));
        String safeDestination = escapeHtml(defaultIfBlank(destinationName, "终点"));
        String safeRouteInfo = formatMultilineHtml(defaultIfBlank(routeInfo, "本次未返回详细文字导航。"));
        String mapBlock = hasText(mapContentId)
                ? """
                    <div class="section-card">
                        <div class="section-head">
                            <span class="section-kicker">ROUTE MAP</span>
                            <h2>路线地图</h2>
                        </div>
                        <div class="map-frame">
                            <img class="map-img" src="cid:%s" alt="驾车路线地图">
                        </div>
                    </div>
                    """.formatted(mapContentId)
                : """
                    <div class="section-card">
                        <div class="section-head">
                            <span class="section-kicker">ROUTE MAP</span>
                            <h2>路线地图</h2>
                        </div>
                        <div class="empty-map">本次未获取到静态路线图，邮件仍保留完整文字导航。</div>
                    </div>
                    """;

        String bodyContent = """
            <div class="summary-card route-summary">
                <div class="summary-label">驾车路线</div>
                <div class="summary-title">%s → %s</div>
                <div class="summary-subtitle">包含路线地图和文字导航，适合出发前快速核对。</div>
                <table role="presentation" class="point-table">
                    <tr>
                        <td class="point-badge start">A</td>
                        <td class="point-body">
                            <span>起点</span>
                            <strong>%s</strong>
                        </td>
                    </tr>
                    <tr>
                        <td class="point-line"></td>
                        <td class="point-spacer"></td>
                    </tr>
                    <tr>
                        <td class="point-badge end">B</td>
                        <td class="point-body">
                            <span>终点</span>
                            <strong>%s</strong>
                        </td>
                    </tr>
                </table>
            </div>
            %s
            <div class="section-card">
                <div class="section-head">
                    <span class="section-kicker">DIRECTIONS</span>
                    <h2>文字导航</h2>
                </div>
                <div class="route-detail">%s</div>
            </div>
            """.formatted(safeOrigin, safeDestination, safeOrigin, safeDestination, mapBlock, safeRouteInfo);

        return buildEmailPage(
                "驾车导航路线",
                "route",
                "ROUTE BRIEFING",
                "驾车导航路线",
                safeOrigin + " → " + safeDestination,
                bodyContent,
                "路线信息来自高德地图接口，实际出行请以实时路况、道路标识和交通规则为准。"
        );
    }

    /**
     * 生成一键出行提醒邮件 HTML 模板。
     *
     * @param originName 起点名称
     * @param destinationName 终点名称
     * @param routeInfo 路线规划文字
     * @param mapContentId 邮件内嵌地图 Content-ID，可为空
     * @param weatherCity 天气城市
     * @param weatherInfo 天气描述
     * @param temperature 温度
     * @param tripAdvice 出行建议
     * @return HTML 格式的一键出行提醒邮件正文
     */
    private String generateTripReminderEmailTemplate(String originName, String destinationName, String routeInfo,
                                                     String mapContentId, String weatherCity, String weatherInfo,
                                                     String temperature, String tripAdvice) {
        // 出行提醒邮件整合路线、地图、天气和建议，是确认预览流程的核心正文模板。
        String safeOrigin = escapeHtml(defaultIfBlank(originName, "起点"));
        String safeDestination = escapeHtml(defaultIfBlank(destinationName, "终点"));
        String safeRouteInfo = formatMultilineHtml(defaultIfBlank(routeInfo, "本次未返回详细文字导航。"));
        String safeWeatherCity = escapeHtml(defaultIfBlank(weatherCity, "目的地"));
        String safeWeatherInfo = escapeHtml(defaultIfBlank(weatherInfo, "暂无天气数据"));
        String safeTemperature = escapeHtml(formatTemperatureText(temperature));
        String safeTripAdvice = formatMultilineHtml(defaultIfBlank(tripAdvice, "建议出发前确认实时路况，预留弹性时间，并按天气情况准备随身物品。"));
        String mapBlock = hasText(mapContentId)
                ? """
                    <div class="section-card">
                        <div class="section-head">
                            <span class="section-kicker">ROUTE MAP</span>
                            <h2>路线地图</h2>
                        </div>
                        <div class="map-frame">
                            <img class="map-img" src="cid:%s" alt="出行路线地图">
                        </div>
                    </div>
                    """.formatted(mapContentId)
                : """
                    <div class="section-card">
                        <div class="section-head">
                            <span class="section-kicker">ROUTE MAP</span>
                            <h2>路线地图</h2>
                        </div>
                        <div class="empty-map">本次未获取到静态路线图，邮件仍保留完整文字导航。</div>
                    </div>
                    """;

        String bodyContent = """
            <div class="summary-card trip-summary">
                <div class="summary-label">一键出行</div>
                <div class="summary-title">%s → %s</div>
                <div class="summary-subtitle">路线、地图、目的地天气和出行建议已合并整理。</div>
                <table role="presentation" class="point-table">
                    <tr>
                        <td class="point-badge start">A</td>
                        <td class="point-body">
                            <span>起点</span>
                            <strong>%s</strong>
                        </td>
                    </tr>
                    <tr>
                        <td class="point-line"></td>
                        <td class="point-spacer"></td>
                    </tr>
                    <tr>
                        <td class="point-badge end">B</td>
                        <td class="point-body">
                            <span>终点</span>
                            <strong>%s</strong>
                        </td>
                    </tr>
                </table>
            </div>
            <table role="presentation" class="metric-table">
                <tr>
                    <td class="metric-cell">
                        <div class="metric-card">
                            <div class="metric-label">目的地天气 · %s</div>
                            <div class="metric-value">%s</div>
                            <div class="temperature-inline">%s</div>
                        </div>
                    </td>
                    <td class="metric-cell">
                        <div class="metric-card metric-card-green">
                            <div class="metric-label">出行建议</div>
                            <div class="advice-text">%s</div>
                        </div>
                    </td>
                </tr>
            </table>
            %s
            <div class="section-card">
                <div class="section-head">
                    <span class="section-kicker">DIRECTIONS</span>
                    <h2>文字导航</h2>
                </div>
                <div class="route-detail">%s</div>
            </div>
            """.formatted(safeOrigin, safeDestination, safeOrigin, safeDestination, safeWeatherCity,
                safeWeatherInfo, safeTemperature, safeTripAdvice, mapBlock, safeRouteInfo);

        return buildEmailPage(
                "出行提醒",
                "trip",
                "TRIP BRIEFING",
                "出行提醒",
                safeOrigin + " → " + safeDestination,
                bodyContent,
                "路线和天气信息来自第三方接口，实际出行请以实时路况、道路标识、交通规则和当地天气为准。"
        );
    }

    /**
     * 构建通用邮件页面骨架。
     *
     * @param pageTitle HTML title 文本
     * @param theme 邮件主题样式标识
     * @param eyebrow 顶部小标签
     * @param heading 主标题
     * @param subtitle 副标题或摘要
     * @param bodyContent 业务正文 HTML
     * @param footerNotice 底部提示说明
     * @return 完整 HTML 邮件页面
     */
    private String buildEmailPage(String pageTitle, String theme, String eyebrow, String heading,
                                  String subtitle, String bodyContent, String footerNotice) {
        // 邮件客户端对 CSS 支持有限，因此模板尽量使用内联 class 和 table 结构保证兼容性。
        return """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>%s</title>
                <style>
                    body { margin: 0; padding: 0; background-color: #f2f5f8; font-family: 'Microsoft YaHei', Arial, sans-serif; color: #172033; }
                    table { border-collapse: collapse; }
                    img { border: 0; line-height: 100%%; outline: none; text-decoration: none; }
                    .preheader { display: none; max-height: 0; overflow: hidden; opacity: 0; color: transparent; }
                    .email-bg { width: 100%%; background-color: #f2f5f8; padding: 32px 12px; }
                    .shell { width: 100%%; max-width: 760px; margin: 0 auto; background-color: #ffffff; border: 1px solid #d8dee8; border-radius: 16px; overflow: hidden; box-shadow: 0 18px 45px rgba(19, 31, 55, 0.14); }
                    .hero { background-color: #172033; color: #ffffff; padding: 34px 38px 32px; border-top: 5px solid #4f7cff; }
                    .theme-weather .hero { background-color: #0f3d57; border-top-color: #47b5a6; }
                    .theme-route .hero { background-color: #172033; border-top-color: #4f7cff; }
                    .theme-trip .hero { background-color: #111827; border-top-color: #20a37a; }
                    .eyebrow { display: inline-block; padding: 6px 10px; border: 1px solid rgba(255,255,255,0.22); border-radius: 999px; color: rgba(255,255,255,0.82); font-size: 11px; line-height: 1; font-weight: 700; letter-spacing: 0; }
                    .hero h1 { margin: 16px 0 8px; color: #ffffff; font-size: 30px; line-height: 1.25; font-weight: 800; letter-spacing: 0; }
                    .hero p { margin: 0; color: rgba(255,255,255,0.82); font-size: 15px; line-height: 1.7; }
                    .content { padding: 30px 38px 36px; }
                    .summary-card { background-color: #f8fafc; border: 1px solid #dce4ef; border-radius: 14px; padding: 22px; }
                    .route-summary { border-left: 4px solid #4f7cff; }
                    .trip-summary { border-left: 4px solid #20a37a; }
                    .summary-label { color: #64748b; font-size: 12px; font-weight: 700; margin-bottom: 8px; }
                    .summary-title { color: #172033; font-size: 22px; font-weight: 800; line-height: 1.4; }
                    .summary-subtitle { margin-top: 8px; color: #5d6b7c; font-size: 14px; line-height: 1.7; }
                    .metric-table { width: 100%%; margin-top: 18px; }
                    .metric-cell { width: 50%%; vertical-align: top; }
                    .metric-cell:first-child { padding-right: 8px; }
                    .metric-cell:last-child { padding-left: 8px; }
                    .metric-card { min-height: 104px; background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 18px; }
                    .metric-card-accent { background-color: #f7fbff; border-color: #cfe4ff; }
                    .metric-card-green { background-color: #f3fbf7; border-color: #c8eadb; }
                    .metric-label { color: #64748b; font-size: 13px; line-height: 1.5; margin-bottom: 8px; }
                    .metric-value { color: #172033; font-size: 22px; line-height: 1.35; font-weight: 800; }
                    .temperature-value { color: #1f66d1; font-size: 38px; line-height: 1; font-weight: 800; }
                    .temperature-inline { margin-top: 8px; color: #1f66d1; font-size: 30px; line-height: 1; font-weight: 800; }
                    .advice-text { color: #175f49; font-size: 14px; line-height: 1.75; }
                    .section-card { margin-top: 22px; background-color: #ffffff; border: 1px solid #e2e8f0; border-radius: 14px; padding: 20px; }
                    .section-head { margin-bottom: 12px; }
                    .section-kicker { display: block; color: #64748b; font-size: 11px; font-weight: 800; line-height: 1.3; margin-bottom: 5px; }
                    .section-head h2 { margin: 0; color: #172033; font-size: 17px; line-height: 1.45; font-weight: 800; }
                    .advice-box { color: #175f49; background-color: #f3fbf7; border: 1px solid #c8eadb; border-radius: 12px; padding: 16px; font-size: 14px; line-height: 1.75; }
                    .point-table { width: 100%%; margin-top: 18px; }
                    .point-badge { width: 40px; height: 40px; border-radius: 999px; text-align: center; vertical-align: middle; color: #ffffff; font-size: 15px; line-height: 40px; font-weight: 800; }
                    .point-badge.start { background-color: #2454d6; }
                    .point-badge.end { background-color: #c43b32; }
                    .point-body { padding-left: 12px; vertical-align: middle; }
                    .point-body span { display: block; color: #64748b; font-size: 12px; line-height: 1.4; margin-bottom: 3px; }
                    .point-body strong { display: block; color: #172033; font-size: 16px; line-height: 1.5; }
                    .point-line { width: 40px; height: 18px; border-left: 2px solid #cbd5e1; }
                    .point-spacer { height: 18px; }
                    .map-frame { background-color: #edf2f7; border: 1px solid #d6dde7; border-radius: 12px; overflow: hidden; }
                    .map-img { display: block; width: 100%%; max-width: 100%%; height: auto; }
                    .empty-map { color: #64748b; background-color: #f8fafc; border: 1px dashed #c7d0dd; border-radius: 12px; padding: 18px; font-size: 14px; line-height: 1.8; }
                    .route-detail { color: #334155; background-color: #f8fafc; border: 1px solid #e2e8f0; border-radius: 12px; padding: 18px; font-size: 14px; line-height: 1.85; }
                    .notice { margin-top: 22px; color: #805800; background-color: #fff8e7; border: 1px solid #f2df9b; border-radius: 12px; padding: 14px 16px; font-size: 13px; line-height: 1.75; }
                    .footer { padding: 18px 38px 30px; color: #8a95a6; font-size: 12px; line-height: 1.7; text-align: center; border-top: 1px solid #edf1f6; }
                    @media screen and (max-width: 640px) {
                        .email-bg { padding: 0; }
                        .shell { border-radius: 0; border-left: 0; border-right: 0; }
                        .hero, .content, .footer { padding-left: 20px !important; padding-right: 20px !important; }
                        .hero h1 { font-size: 25px !important; }
                        .metric-cell { display: block !important; width: 100%% !important; padding-left: 0 !important; padding-right: 0 !important; }
                        .metric-cell + .metric-cell { margin-top: 12px !important; }
                        .summary-title { font-size: 19px !important; }
                    }
                </style>
            </head>
            <body>
                <div class="preheader">%s</div>
                <div class="email-bg">
                    <table role="presentation" class="shell theme-%s">
                        <tr>
                            <td class="hero">
                                <span class="eyebrow">%s</span>
                                <h1>%s</h1>
                                <p>%s</p>
                            </td>
                        </tr>
                        <tr>
                            <td class="content">
                                %s
                                <div class="notice">%s</div>
                            </td>
                        </tr>
                        <tr>
                            <td class="footer">
                                此邮件由 TripMail · AI 出行与邮件助手 自动发送，请勿直接回复。<br>
                                如有疑问，请联系系统管理员。
                            </td>
                        </tr>
                    </table>
                </div>
            </body>
            </html>
            """.formatted(escapeHtml(pageTitle), escapeHtml(subtitle), theme, eyebrow, heading, subtitle, bodyContent, footerNotice);
    }

    /**
     * 返回非空文本，空值时使用兜底文案。
     *
     * @param value 原始文本
     * @param fallback 兜底文本
     * @return 可安全展示的文本
     */
    private String defaultIfBlank(String value, String fallback) {
        // 将空字符串统一替换成业务兜底文案，避免邮件中出现 null 或空块。
        return hasText(value) ? value.trim() : fallback;
    }

    /**
     * 统一格式化温度文本。
     *
     * @param temperature 原始温度文本
     * @return 带摄氏度单位或“暂无”的温度文本
     */
    private String formatTemperatureText(String temperature) {
        // 天气接口有时只返回数字，这里统一补上摄氏度单位。
        String value = defaultIfBlank(temperature, "暂无");
        if ("暂无".equals(value) || value.endsWith("℃") || value.endsWith("°C") || value.endsWith("°c")) {
            return value;
        }
        return value + "℃";
    }

    /**
     * 将多行纯文本转换为安全 HTML。
     *
     * @param value 原始多行文本
     * @return 已转义并把换行替换为 br 标签的 HTML 片段
     */
    private String formatMultilineHtml(String value) {
        // 路线步骤包含多行文本，先 HTML 转义再把换行转成 <br>。
        return escapeHtml(value)
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replace("\n", "<br>");
    }

    /**
     * 根据天气描述和温度生成天气提醒建议。
     *
     * @param weatherInfo 天气描述
     * @param temperature 温度文本
     * @return 天气出行建议
     */
    private String buildWeatherAdvice(String weatherInfo, String temperature) {
        // 根据常见天气关键词和温度阈值生成安全、保守的出行建议。
        String info = defaultIfBlank(weatherInfo, "");
        Integer temperatureValue = parseTemperatureValue(temperature);
        StringBuilder advice = new StringBuilder();

        if (info.contains("雨") || info.contains("雷") || info.contains("阵雨")) {
            advice.append("有降水可能，建议携带雨具，驾车或步行时预留更多通行时间。");
        } else if (info.contains("雪") || info.contains("冰")) {
            advice.append("低温或湿滑路面风险较高，建议注意保暖，并提前确认道路通行情况。");
        } else if (info.contains("雾") || info.contains("霾")) {
            advice.append("能见度或空气质量可能受影响，建议减少户外停留，出行时注意防护。");
        } else if (info.contains("晴")) {
            advice.append("天气整体适合出行，建议注意防晒并及时补水。");
        }

        if (temperatureValue != null) {
            if (temperatureValue >= 35) {
                appendAdvice(advice, "当前温度较高，建议避开长时间暴晒，准备饮水和防晒用品。");
            } else if (temperatureValue <= 5) {
                appendAdvice(advice, "当前温度较低，建议增加保暖衣物，老人或儿童外出更需注意防寒。");
            }
        }

        if (advice.isEmpty()) {
            advice.append("建议出发前再次确认实时天气，按温度调整衣物，并预留弹性出行时间。");
        }
        return advice.toString();
    }

    /**
     * 从温度文本中提取整数值。
     *
     * @param temperature 温度文本，例如“28℃”
     * @return 可解析时返回整数温度，否则返回 null
     */
    private Integer parseTemperatureValue(String temperature) {
        // 从 “28℃”“-2°C” 等字符串中提取整数温度，用于建议规则判断。
        if (!hasText(temperature)) {
            return null;
        }
        String numberText = temperature.replaceAll("[^0-9\\-]", "");
        if (!hasText(numberText) || "-".equals(numberText)) {
            return null;
        }
        try {
            return Integer.parseInt(numberText);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 向建议文本后追加一句建议，并自动处理句子之间的空格。
     *
     * @param advice 正在构建的建议文本
     * @param text 要追加的建议内容
     */
    private void appendAdvice(StringBuilder advice, String text) {
        // 多条建议之间补空格，保证邮件正文阅读自然。
        if (!advice.isEmpty()) {
            advice.append(" ");
        }
        advice.append(text);
    }

    /**
     * 转义 HTML 特殊字符，防止外部文本破坏邮件模板。
     *
     * @param value 原始文本
     * @return 已转义的安全文本
     */
    private String escapeHtml(String value) {
        // 所有进入 HTML 模板的外部文本都必须转义，避免注入标签或破坏布局。
        if (value == null) {
            return "";
        }
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    /**
     * 下载高德静态地图图片字节。
     *
     * @param staticMapUrl 高德静态地图 URL
     * @return 图片字节数组
     * @throws IOException HTTP 状态异常、返回内容不是图片或读取失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    private byte[] fetchStaticMapBytes(String staticMapUrl) throws IOException, InterruptedException {
        // 下载高德静态地图图片，返回字节数组供 MimeMessageHelper.addInline 使用。
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(staticMapUrl))
                .GET()
                .build();
        HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("静态地图图片请求失败，HTTP状态码：" + response.statusCode());
        }

        String contentType = response.headers().firstValue("Content-Type").orElse("");
        if (!contentType.toLowerCase().startsWith("image/")) {
            throw new IOException("静态地图接口未返回图片，Content-Type：" + contentType);
        }

        return response.body();
    }

    /**
     * 判断字符串是否包含有效文本。
     *
     * @param value 待判断字符串
     * @return true 表示字符串非 null 且去除首尾空白后非空
     */
    private boolean hasText(String value) {
        // Spring 风格的简化文本判空工具，避免引入额外工具类依赖。
        return value != null && !value.trim().isEmpty();
    }

    /**
     * 验证邮箱地址格式
     *
     * @param email 邮箱地址
     * @return true表示格式正确，false表示格式错误
     */
    public boolean validateEmail(String email) {
        if (email == null || email.isEmpty()) {
            return false;
        }
        String emailRegex = "^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$";
        return email.matches(emailRegex);
    }
}
