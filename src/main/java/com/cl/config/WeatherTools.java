package com.cl.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

@Component
public class WeatherTools {
    // JDK HttpClient 是线程安全的，这里作为静态对象复用，避免每次查询天气都重新创建连接客户端。
    private static final HttpClient client = HttpClient.newHttpClient();
    // Jackson ObjectMapper 用于解析聚合数据天气接口返回的 JSON。
    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * 天气查询的结构化结果。
     * success 表示接口是否查询成功；失败时 message 会保存第三方接口返回的失败原因。
     */
    public record WeatherResult(boolean success, String cityName, String weatherInfo, String temperature, String message) {
    }

    /**
     * Spring AI 暴露给模型调用的天气工具方法。
     *
     * @param location 用户输入的城市名称，例如“上海”“乐山”
     * @return 可直接展示给用户的天气查询结果文本
     * @throws IOException 第三方天气接口请求或 JSON 解析失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    @Tool(description = "根据用户输入的城市名称，查询该城市的天气情况，然后以字符串的形式返回")
    public String weatherFunction(String location) throws IOException, InterruptedException {
        // Spring AI 工具方法对外返回自然语言字符串，便于模型直接组织回复。
        WeatherResult result = weatherDetailFunction(location);
        if (!result.success()) {
            return result.message();
        }
        return String.format(
                "查询成功！\n%s的天气情况：%s\n当前温度：%s℃\n",
                result.cityName(),
                result.weatherInfo(),
                result.temperature()
        );
    }

    /**
     * 查询天气详情并返回结构化结果。
     *
     * @param location 城市名称，会在请求前进行 URL 编码
     * @return WeatherResult，包含是否成功、城市、天气、温度和错误信息
     * @throws IOException 第三方接口请求或响应解析失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    public WeatherResult weatherDetailFunction(String location) throws IOException, InterruptedException {
        // API Key 从环境变量读取，避免把第三方平台密钥硬编码到源码中。
        String apiKey = System.getenv("JUHE_WEATHER_KEY");
        if (apiKey == null || apiKey.isBlank()) return new WeatherResult(false, "", "", "", "尚未配置天气服务");
        // 城市名可能包含中文或空格，必须先进行 URL 编码后再拼接到查询地址中。
        String encodedLocation = java.net.URLEncoder.encode(location, StandardCharsets.UTF_8);
        String url = "https://apis.juhe.cn/simpleWeather/query?key="+apiKey+"&city="+encodedLocation;

        HttpRequest request = HttpRequest
                .newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        String json = response.body();
        // 读取 JSON 根节点，后续所有字段都从该节点向下提取。
        JsonNode rootNode = mapper.readTree(json);

        // 聚合数据接口 error_code 为 0 表示成功，非 0 时 reason 中通常包含失败原因。
        int errorCode = rootNode.path("error_code").asInt();
        if (errorCode != 0) {
            String reason = rootNode.path("reason").asText("天气查询失败");
            return new WeatherResult(false, "", "", "", reason);
        }
        // result 保存城市级数据，realtime 保存当前实时天气。
        JsonNode resultNode = rootNode.path("result");
        JsonNode realtimeNode = resultNode.path("realtime");
        // 提取页面和邮件中实际展示的城市、天气描述和温度。
        String name = resultNode.path("city").asText();
        String text = realtimeNode.path("info").asText();
        String temperature = realtimeNode.path("temperature").asText();

        return new WeatherResult(true, name, text, temperature, "查询成功");
    }

    /**
     * 本地调试入口，用于单独验证天气查询工具是否可用。
     *
     * @param args 命令行参数，本方法未使用
     * @throws IOException 天气接口请求失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        // 本地手动调试入口：直接运行该类可验证天气 API Key 与接口连通性。
        WeatherTools weatherTools = new WeatherTools();
        System.out.println(weatherTools.weatherFunction("上海"));
    }
}
