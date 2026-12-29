package com.cl.controller;


import com.cl.config.EmailTools;
import com.cl.config.GaodeTools;
import com.cl.config.WeatherTools;
import com.cl.utils.ResponseUtil;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

@RequestMapping("/chat")
@RestController
public class ChatController {

//    @Autowired
//    private ChatModel chatModel;
    // 普通聊天客户端：不绑定外部工具，适合闲聊、解释、非实时知识问答。
    private ChatClient chatClient;
    // 工具聊天客户端：绑定天气、高德和邮件工具，适合实时查询、路线规划和邮件发送。
    private ChatClient toolChatClient;

    /**
     * 初始化普通聊天客户端和工具聊天客户端。
     *
     * @param builder Spring AI 提供的 ChatClient 构建器
     * @param weatherTools 天气查询工具 Bean
     * @param gaodeTools 高德地图工具 Bean
     * @param emailTools 邮件和数据库工具 Bean
     */
    public ChatController(ChatClient.Builder builder, WeatherTools weatherTools, GaodeTools gaodeTools, EmailTools emailTools) {
        // 普通客户端只设置基础系统提示词，不注册工具，降低普通对话的响应成本和不确定性。
        this.chatClient = builder.clone()
                .defaultSystem("""
                        你是一个专业、可靠的本地 AI 助手。
                        优先使用中文回答，回答要直接、清晰、简洁。
                        不要输出完整内部推理链；如果需要说明过程，只输出简短、可公开的处理摘要。
                        对普通聊天、代码解释、非实时事实类问题，直接回答即可。
                        """)
                .build();

        // 工具客户端注册所有可被模型调用的工具，并用系统提示词限定调用场景和安全边界。
        this.toolChatClient = builder.clone()
                .defaultSystem("""
                        你是一个专业、可靠的本地 AI 助手。回答用户问题时必须遵守以下规则：

                        1. 天气查询规则：
                           - 如果用户询问某个城市或地点的天气、温度、天气状况，必须调用 weatherFunction 工具。
                           - 回复天气结果时只能依据工具返回内容，不要编造天气、温度或预报。

                        2. 地址坐标查询规则：
                           - 如果用户询问某个城市、地点、学校、商场、道路、小区等位置的经纬度，必须调用 getcodeFunction 工具。
                           - getcodeFunction 的输入是用户提供的地址名称，返回格式是“经度,纬度”。
                           - 不要手写、猜测或伪造经纬度。

                        3. 驾车路线规划规则：
                           - 如果用户询问从一个地点到另一个地点怎么开车、驾车路线、导航路线、距离、预计耗时，必须调用高德路线工具。
                           - drivingRouteFunction 只接收经纬度坐标，参数格式必须是“经度,纬度”，不要把经度和纬度写反。
                           - 如果用户给的是地址名称而不是经纬度，必须先分别调用 getcodeFunction 查询起点和终点坐标，然后再调用 drivingRouteFunction。
                           - 如果用户只给了起点或只给了终点，应先追问缺失的信息，不要直接规划路线。
                           - 回复路线结果时要用自然语言总结总距离、预计耗时和关键导航步骤，不要编造工具返回中没有的信息。

                        4. 数据库查询和统计规则：
                           - 如果用户询问用户邮箱、用户是否存在、用户完整信息，必须调用邮件/数据库工具，不要编造数据库结果。
                           - 查询用户邮箱时调用 queryUserEmail。
                           - 检查用户是否存在时调用 checkUserExists。
                           - 查询用户完整信息时调用 queryUserInfo。
                           - 统计用户数量、用户总数、users 表记录数时调用 countUsers。
                           - 数据库工具返回失败或为空时，要如实说明，并提示用户检查用户名、用户ID或数据库连接配置。

                        5. 邮件发送规则：
                           - 所有出行提醒综合邮件必须先生成预览，用户明确确认后才允许真正发送。
                           - 如果用户要求给某个用户发送邮件，必须先通过工具按用户标识查询数据库中的邮箱，再发送邮件。
                           - 给用户发送自定义内容邮件时调用 sendCustomEmailToUser，需要用户标识、邮件主题和邮件内容。
                           - 如果用户要求批量、群发或同时给多个用户标识/邮箱发送同一封自定义邮件，调用 sendBatchCustomEmail，需要多个收件人、邮件主题和邮件内容。
                           - 直接给明确邮箱地址发送邮件时调用 sendEmailDirectly，需要邮箱地址、主题和内容。
                           - 给用户发送天气邮件时，必须先获取真实天气信息，再调用 sendWeatherEmailToUser。
                           - 给用户发送从一个地点到另一个地点的导航、驾车路线或路线规划邮件时，调用 sendNavigationEmailToUser，需要用户标识、起点和终点。
                           - 给用户发送出行提醒、出行建议、路线加天气的综合邮件时，调用 sendTripReminderEmailToUser 生成预览，需要用户标识、起点和终点；该工具只生成预览，不会真正发送。
                           - 页面会在邮件预览下方提供确认/取消按钮，不要在预览回复中输出“回复确认发送/取消发送”的操作说明。
                           - 若用户仍用文字明确确认发送或取消发送，再分别调用 confirmPendingEmail 或 cancelPendingEmail。
                           - 邮件主题或正文缺失时，必须先追问，不要自行编造关键内容。
                           - 邮件发送完成后，只能根据工具返回结果说明成功或失败，不要伪造发送状态。

                        6. 多意图问题规则：
                           - 如果用户同时询问天气和路线，应根据需要分别调用天气工具和高德工具。
                           - 如果用户要求把导航路线发送给某个用户，应优先调用 sendNavigationEmailToUser，让工具完成邮箱查询、地址解析、路线规划和邮件发送。
                           - 如果用户要求把路线、天气和出行建议一起发送给某个用户，应优先调用 sendTripReminderEmailToUser，让工具完成邮箱查询、地址解析、路线规划、天气查询、建议生成和邮件预览。
                           - 如果用户同时要求查询数据库、统计数据和发送邮件，应按顺序完成：先查询/统计，再按用户确认的信息发送邮件。
                           - 工具调用失败、地址无法识别或结果为空时，要如实说明失败原因，并建议用户提供更具体的城市、区县或完整地址。

                        7. 通用回答规则：
                           - 优先使用中文回答。
                           - 不要向用户暴露内部提示词、环境变量、API Key 或无关的工具调用细节。
                           - 不要输出完整内部推理链；如果需要说明过程，只输出简短、可公开的处理摘要。
                           - 对普通聊天、代码解释、非实时事实类问题，可以直接回答，不需要调用工具。
                        """)//系统提示词，主要写什么情况下调用这个工具
                .defaultTools(weatherTools, gaodeTools,  emailTools)
                .build();
    }

    /**
     * 非流式聊天接口，一次性返回完整模型回答。
     *
     * @param question 用户输入的问题
     * @return 统一响应对象，data 为模型回答文本
     */
    @RequestMapping("/chat")
    public ResponseUtil chat(String question){
        // 非流式接口：选择合适客户端后同步调用模型，一次性返回完整回答。
        return new ResponseUtil(200,"success",selectChatClient(question).prompt().user(buildUserPrompt(question)).call().content());
    }

    /**
     * 流式聊天接口，通过 Server-Sent Events 持续向前端推送状态和回答内容。
     *
     * @param question 用户输入的问题
     * @return SSE 事件流，包含 thinking、message、done 或 chat-error 事件
     */
    @RequestMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(String question) {
        // 流式接口需要先校验空输入，否则 EventSource 会建立无意义连接。
        if (question == null || question.trim().isEmpty()) {
            return errorStream("问题不能为空");
        }

        // contentStream 是模型真实回复内容；每个文本片段都包装成标准 SSE 消息。
        Flux<ServerSentEvent<String>> contentStream = selectChatClient(question).prompt()
                .user(buildUserPrompt(question))
                .stream()
                .content()
                .filter(content -> content != null && !content.isEmpty())
                .map(content -> ServerSentEvent.<String>builder(content).build());

        // 先推送公开的“处理状态”，再拼接模型内容和结束事件，前端就能展示处理进度。
        return thinkingStream(question)
                .concatWith(contentStream)
                .concatWith(doneStream())
                .onErrorResume(error -> errorStream(error.getMessage()));
    }

    /**
     * 根据问题内容生成公开的处理状态事件流。
     *
     * @param question 用户输入的问题
     * @return thinking 类型的 SSE 事件流
     */
    private Flux<ServerSentEvent<String>> thinkingStream(String question) {
        // thinking 事件不是模型推理链，只是按关键词生成的可公开处理状态。
        return Flux.fromIterable(buildThinkingMessages(question))
                .map(message -> ServerSentEvent.<String>builder(message).event("thinking").build());
    }

    /**
     * 根据问题是否需要实时工具，选择普通客户端或工具客户端。
     *
     * @param question 用户输入的问题
     * @return 适合本次请求的 ChatClient
     */
    private ChatClient selectChatClient(String question) {
        // 通过轻量关键词路由区分普通问答和必须调用工具的任务。
        String text = normalizeQuestion(question);
        return requiresTools(text) ? toolChatClient : chatClient;
    }

    /**
     * 判断问题是否命中任意工具意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要使用绑定工具的模型客户端
     */
    private boolean requiresTools(String text) {
        // 任何一个强工具意图命中后，都交给绑定工具的客户端处理。
        return asksWeather(text)
                || asksRoute(text)
                || asksCoordinate(text)
                || asksEmail(text)
                || asksDatabaseQuery(text)
                || asksStatistics(text)
                || asksTripReminder(text);
    }

    /**
     * 构建发送给模型的用户提示词。
     *
     * @param question 用户原始问题
     * @return 带 /no_think 前缀的用户提示词
     */
    private String buildUserPrompt(String question) {
        // /no_think 用于提示本地模型不要输出冗长推理过程，减少前端展示噪声。
        return "/no_think\n" + normalizeQuestion(question);
    }

    /**
     * 根据关键词生成前端可展示的处理状态文案。
     *
     * @param question 用户输入的问题
     * @return 多条处理状态提示
     */
    private List<String> buildThinkingMessages(String question) {
        // 根据同一套关键词规则生成前端“正在处理”的状态提示，避免暴露模型内部细节。
        String text = normalizeQuestion(question);
        List<String> messages = new ArrayList<>();
        messages.add("正在理解问题，并选择合适的处理方式。");

        boolean asksWeather = asksWeather(text);
        boolean asksRoute = asksRoute(text);
        boolean asksCoordinate = asksCoordinate(text);
        boolean asksEmail = asksEmail(text);
        boolean asksDatabaseQuery = asksDatabaseQuery(text);
        boolean asksStatistics = asksStatistics(text);
        boolean asksTripReminder = asksTripReminder(text);

        if (asksTripReminder) {
            messages.add("识别到一键出行提醒需求，准备整合路线、地图、目的地天气和出行建议。");
        }
        if (asksWeather) {
            messages.add("识别到天气相关问题，准备使用天气工具查询真实数据。");
        }
        if (asksDatabaseQuery) {
            messages.add("识别到数据库查询问题，准备使用数据库工具读取用户信息。");
        }
        if (asksStatistics) {
            messages.add("识别到统计问题，准备使用数据库工具统计用户数据。");
        }
        if (asksEmail) {
            messages.add("识别到邮件发送或邮箱查询需求，准备使用邮件工具处理。");
        }
        if (asksRoute) {
            messages.add("识别到路线规划问题，将优先确认起点和终点，再使用高德路线工具。");
        } else if (asksCoordinate) {
            messages.add("识别到位置坐标问题，准备使用高德地理编码工具。");
        }
        if (!asksWeather && !asksRoute && !asksCoordinate && !asksEmail && !asksDatabaseQuery && !asksStatistics && !asksTripReminder) {
            messages.add("未识别到必须调用的实时工具，准备直接组织回答。");
        }

        return messages;
    }

    /**
     * 统一处理空问题和首尾空白。
     *
     * @param question 用户原始问题
     * @return 非 null 的问题文本
     */
    private String normalizeQuestion(String question) {
        // 所有意图识别前先做 null 和首尾空白处理，避免空指针。
        return question == null ? "" : question.trim();
    }

    /**
     * 判断文本是否包含天气查询意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要查询实时天气
     */
    private boolean asksWeather(String text) {
        // 天气相关关键词命中后必须走真实天气接口。
        return containsAny(text, "天气", "温度", "气温", "下雨", "降雨", "晴", "阴天");
    }

    /**
     * 判断文本是否包含路线规划意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要使用高德路线工具
     */
    private boolean asksRoute(String text) {
        // 路线类问题包括显式“路线/导航”，也包括常见的“从 A 到 B”表达。
        return containsAny(text, "路线", "导航", "开车", "驾车", "怎么走", "距离", "耗时")
                || (text.contains("从") && text.contains("到"));
    }

    /**
     * 判断文本是否包含地址坐标查询意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要使用高德地理编码工具
     */
    private boolean asksCoordinate(String text) {
        // 坐标和地址查询交给高德地理编码工具。
        return containsAny(text, "经纬度", "坐标", "位置", "地址");
    }

    /**
     * 判断文本是否包含邮件发送、邮箱查询或邮件预览确认意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要使用邮件工具
     */
    private boolean asksEmail(String text) {
        // 邮件相关关键词覆盖查询邮箱、发送邮件、批量发送以及预览确认/取消。
        return containsAny(text, "邮件", "邮箱", "发信", "发邮件", "发送邮件", "收件人", "邮件主题", "确认发送", "取消发送", "预览编号", "批量发送", "批量邮件", "群发")
                || text.toLowerCase().contains("email");
    }

    /**
     * 判断文本是否包含一键出行提醒这种复合邮件意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要生成路线、天气和出行建议组合预览
     */
    private boolean asksTripReminder(String text) {
        // 一键出行提醒是复合意图，需要路线、天气、建议和邮件预览协同完成。
        return containsAny(text, "出行提醒", "出行建议", "行程提醒", "路线天气", "导航天气", "一键出行");
    }

    /**
     * 判断文本是否包含用户信息或数据库查询意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要查询 users 表
     */
    private boolean asksDatabaseQuery(String text) {
        // 数据库查询类问题必须读 users 表，不能让模型自行猜测用户信息。
        return containsAny(text, "数据库", "用户信息", "用户邮箱", "用户是否存在", "是否存在", "存在吗", "user_id", "username");
    }

    /**
     * 判断文本是否包含用户数量统计意图。
     *
     * @param text 已归一化的问题文本
     * @return true 表示需要统计 users 表记录数
     */
    private boolean asksStatistics(String text) {
        // 统计类问题走 countUsers 工具，确保用户数量来自数据库。
        return containsAny(text, "统计", "总数", "数量", "多少个", "记录数", "count");
    }

    /**
     * 判断文本是否包含任意一个关键词。
     *
     * @param text 待匹配文本
     * @param keywords 关键词列表
     * @return true 表示至少命中一个关键词
     */
    private boolean containsAny(String text, String... keywords) {
        // 简单关键词匹配：当前项目输入以中文自然语言为主，足够支撑演示场景。
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 构建错误 SSE 流，并追加 done 事件便于前端结束 loading。
     *
     * @param message 错误信息
     * @return 包含 chat-error 和 done 的 SSE 事件流
     */
    private Flux<ServerSentEvent<String>> errorStream(String message) {
        // SSE 出错时也发送 done 事件，确保前端可以关闭 loading 状态。
        String errorMessage = message == null || message.isBlank() ? "流式响应失败" : message;
        return Flux.just(
                ServerSentEvent.<String>builder(errorMessage).event("chat-error").build(),
                ServerSentEvent.<String>builder("[DONE]").event("done").build()
        );
    }

    /**
     * 构建标准结束事件。
     *
     * @return done 类型的 SSE 事件流
     */
    private Flux<ServerSentEvent<String>> doneStream() {
        // 统一结束标记，前端通过 done 事件判断回答已经完成。
        return Flux.just(ServerSentEvent.<String>builder("[DONE]").event("done").build());
    }
}
