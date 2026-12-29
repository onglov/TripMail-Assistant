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
import java.util.ArrayList;
import java.util.List;

@Component
public class GaodeTools {
    // 高德地理编码、路径规划和静态地图都通过 HTTP 请求完成，复用客户端可减少重复创建成本。
    private static final HttpClient client = HttpClient.newHttpClient();
    // ObjectMapper 负责解析高德 Web 服务接口返回的 JSON 数据。
    private static final ObjectMapper mapper = new ObjectMapper();

    /**
     * 驾车路线的结构化返回。
     * routeInfo 用于聊天回复和邮件正文；staticMapUrl 用于邮件内嵌静态路线图。
     */
    public record DrivingRouteResult(boolean success, String routeInfo, String staticMapUrl) {
    }

    /**
     * Spring AI 暴露给模型调用的驾车路线规划工具。
     *
     * @param origin 起点坐标，格式为“经度,纬度”
     * @param destination 终点坐标，格式为“经度,纬度”
     * @return 可直接回复给用户的驾车路线文字说明
     * @throws IOException 高德接口请求或 JSON 解析失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    @Tool(name = "drivingRouteFunction", description = "根据起点的经纬度和终点的经纬度（格式为 经度,纬度，如 116.481028,39.989643），查询驾车路线规划信息，并以字符串形式返回")
    public String drivingRouteFunction(String origin, String destination) throws IOException, InterruptedException {
        // 工具暴露给模型时只返回路线文本；邮件场景会调用 detail 方法取得地图 URL。
        return drivingRouteDetailFunction(origin, destination).routeInfo();
    }

    /**
     * 查询驾车路线详情，并额外生成静态地图 URL。
     *
     * @param origin 起点坐标，格式为“经度,纬度”
     * @param destination 终点坐标，格式为“经度,纬度”
     * @return DrivingRouteResult，包含路线文本和静态地图地址
     * @throws IOException 高德接口请求或 JSON 解析失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    public DrivingRouteResult drivingRouteDetailFunction(String origin, String destination) throws IOException, InterruptedException {
        // 从环境变量中获取高德 Web服务 API Key
        String apiKey = System.getenv("GAODE_API_KEY");
        if (apiKey == null || apiKey.isBlank()) return new DrivingRouteResult(false, "高德接口调用失败，尚未配置地图服务", "");

        // 构建高德驾车路径规划 API URL
        String url = "https://restapi.amap.com/v3/direction/driving?key=" + apiKey
                + "&origin=" + origin
                + "&destination=" + destination
                + "&extensions=base&output=json";

        HttpRequest request = HttpRequest
                .newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        String json = response.body();

        JsonNode root = mapper.readTree(json);

        // 校验高德接口返回状态
        String status = root.findPath("status").asText();
        if (!"1".equals(status)) {
            String info = root.findPath("info").asText();
            return new DrivingRouteResult(false, "高德接口调用失败，原因：" + info, "");
        }

        // 解析路线核心数据节点
        JsonNode paths = root.findPath("route").findPath("paths");
        if (!paths.isArray() || paths.isEmpty()) {
            return new DrivingRouteResult(false, "高德接口未返回可用的驾车路线", "");
        }

        JsonNode path = paths.get(0);

        // 高德返回的 distance 和 duration 都是字符串，保留原始单位后再转成人类可读格式。
        String distance = path.findPath("distance").asText(); // 全程距离，单位：米
        String durationSecondsStr = path.findPath("duration").asText(); // 预计耗时，单位：秒

        // 将秒数转化为时分格式
        String durationText = convertSecondsToTime(durationSecondsStr);

        // 循环提取具体导航步骤 (steps)
        JsonNode steps = path.findPath("steps");
        StringBuilder routeDetails = new StringBuilder();
        // 收集每个导航步骤的 polyline，后续用于生成静态地图路径。
        String routePolyline = collectRoutePolyline(steps);
        if (steps.isArray()) {
            for (int i = 0; i < steps.size(); i++) {
                String instruction = steps.get(i).findPath("instruction").asText();
                routeDetails.append(String.format("\n 步骤 %d: %s", i + 1, instruction));
            }
        }

        String routeInfo = String.format("驾车路线规划成功！全程总距离为 %s 米，预计耗时 %s。详细导航步骤如下：%s",
                distance, durationText, routeDetails.toString());
        // 静态地图 URL 只拼接地址，不在这里下载图片；真正下载发生在邮件发送服务中。
        String staticMapUrl = buildStaticMapUrl(apiKey, origin, destination, routePolyline);

        return new DrivingRouteResult(true, routeInfo, staticMapUrl);
    }

    /**
     * Spring AI 暴露给模型调用的地理编码工具。
     *
     * @param address 城市名、学校、商场、道路、小区或完整地址
     * @return 地址对应的“经度,纬度”字符串；失败时返回失败原因文本
     * @throws IOException 高德接口请求或 JSON 解析失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    @Tool(name = "getcodeFunction", description = "根据用户输入的城市名或具体地址，查询其对应的经纬度坐标，并以 '经度,纬度' 字符串形式返回")
    public String getcodeFunction(String address) throws IOException, InterruptedException {
        // 从环境变量中获取高德 Web服务 API Key
        String apiKey = System.getenv("GAODE_API_KEY");
        if (apiKey == null || apiKey.isBlank()) return "高德接口调用失败，尚未配置地图服务";

        // 对中文地址进行 URL 编码，防止请求因特殊字符或中文报错
        String encodedAddress = java.net.URLEncoder.encode(address, java.nio.charset.StandardCharsets.UTF_8);

        // 构建高德地理编码 API URL
        String url = "https://restapi.amap.com/v3/geocode/geo?key=" + apiKey + "&address=" + encodedAddress;

        HttpRequest request = HttpRequest
                .newBuilder()
                .uri(URI.create(url))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        String json = response.body();

        JsonNode root = mapper.readTree(json);

        // 校验返回状态
        String status = root.findPath("status").asText();
        if (!"1".equals(status)) {
            String info = root.findPath("info").asText();
            return "地址解析失败，原因：" + info;
        }

        // 解析 geocodes 数组
        JsonNode geocodes = root.findPath("geocodes");
        if (geocodes.isArray() && geocodes.size() > 0) {
            // 获取匹配度最高的第一个结果的经纬度 (格式为: 103.765825,29.552116)
            return geocodes.get(0).findPath("location").asText();
        }

        return "未找到该地址对应的经纬度坐标";
    }

    /**
     * 将高德接口返回的秒数字符串转换为更适合用户阅读的时长文本。
     *
     * @param secondsStr 高德接口返回的秒数字符串
     * @return “X小时Y分钟”或“Y分钟”；解析失败时返回原始秒数文本
     */
    private String convertSecondsToTime(String secondsStr) {
        try {
            long totalSeconds = Long.parseLong(secondsStr);
            long hours = totalSeconds / 3600;
            long minutes = (totalSeconds % 3600) / 60;

            if (hours > 0) {
                return String.format("%d小时%d分钟", hours, minutes);
            } else {
                return String.format("%d分钟", minutes);
            }
        } catch (NumberFormatException e) {
            return secondsStr + "秒"; // 转换异常时降级返回原始秒数
        }
    }

    /**
     * 从高德路线步骤中提取 polyline 点位，并合并为静态地图可用的路径字符串。
     *
     * @param steps 高德路径规划返回的 steps 节点
     * @return 用分号拼接的坐标点字符串；没有可用点位时返回空字符串
     */
    private String collectRoutePolyline(JsonNode steps) {
        // 没有 steps 时无法绘制路线，只返回空字符串，让邮件模板展示文字导航即可。
        if (!steps.isArray()) {
            return "";
        }

        List<String> points = new ArrayList<>();
        for (JsonNode step : steps) {
            // 每个 step 的 polyline 是多个 “经度,纬度” 点，用分号分隔。
            String polyline = step.findPath("polyline").asText();
            if (polyline == null || polyline.isBlank()) {
                continue;
            }
            for (String point : polyline.split(";")) {
                if (!point.isBlank() && (points.isEmpty() || !points.get(points.size() - 1).equals(point))) {
                    points.add(point);
                }
            }
        }

        return limitPolylinePoints(points, 80);
    }

    /**
     * 对路线点位进行等距抽样，避免静态地图 URL 因点位过多而过长。
     *
     * @param points 原始路线点位列表
     * @param maxPoints 最多保留的点位数量
     * @return 抽样后的路线点位字符串
     */
    private String limitPolylinePoints(List<String> points, int maxPoints) {
        // 静态地图 URL 长度有限，点位过多时按比例抽样，保留起终点和大致路线形状。
        if (points.isEmpty()) {
            return "";
        }
        if (points.size() <= maxPoints) {
            return String.join(";", points);
        }

        List<String> sampled = new ArrayList<>();
        for (int i = 0; i < maxPoints; i++) {
            int index = (int) Math.round((double) i * (points.size() - 1) / (maxPoints - 1));
            String point = points.get(index);
            if (sampled.isEmpty() || !sampled.get(sampled.size() - 1).equals(point)) {
                sampled.add(point);
            }
        }
        return String.join(";", sampled);
    }

    /**
     * 根据起点、终点和路线点位拼接高德静态地图 URL。
     *
     * @param apiKey 高德 Web 服务 API Key
     * @param origin 起点坐标
     * @param destination 终点坐标
     * @param routePolyline 路线 polyline 点位
     * @return 可下载路线图图片的静态地图 URL
     */
    private String buildStaticMapUrl(String apiKey, String origin, String destination, String routePolyline) {
        // A/B 标记分别表示起点和终点，paths 参数用于绘制蓝色路线。
        String markers = "mid,0x2454d6,A:" + origin + "|mid,0xc7352b,B:" + destination;
        StringBuilder url = new StringBuilder("https://restapi.amap.com/v3/staticmap?");
        appendQueryParam(url, "size", "750*420");
        appendQueryParam(url, "scale", "2");
        appendQueryParam(url, "markers", markers);
        if (routePolyline != null && !routePolyline.isBlank()) {
            appendQueryParam(url, "paths", "8,0x2454d6,0.85,,:".concat(routePolyline));
        }
        appendQueryParam(url, "key", apiKey);
        return url.toString();
    }

    /**
     * 向 URL 追加一个已编码的查询参数。
     *
     * @param url 正在拼接的 URL
     * @param name 参数名
     * @param value 参数值，允许为空
     */
    private void appendQueryParam(StringBuilder url, String name, String value) {
        // 所有查询参数统一编码，防止逗号、竖线、中文等字符破坏 URL。
        if (url.charAt(url.length() - 1) != '?') {
            url.append('&');
        }
        url.append(name)
                .append('=')
                .append(java.net.URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8));
    }

    /**
     * 本地调试入口，用于验证地理编码和驾车路线规划接口。
     *
     * @param args 命令行参数，本方法未使用
     * @throws IOException 高德接口请求失败时抛出
     * @throws InterruptedException HTTP 请求被中断时抛出
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        // 本地手动调试入口：先把地址转经纬度，再验证驾车路线接口。
        GaodeTools gaodeTools = new GaodeTools();

        String origin = "乐山师范学院";
        String destination = "乐山市市中区万达广场";

        System.out.println(gaodeTools.drivingRouteFunction(gaodeTools.getcodeFunction(origin), gaodeTools.getcodeFunction(destination)));
    }
}
