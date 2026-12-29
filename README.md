# TripMail · AI 出行与邮件助手

**Java 21 · Spring Boot 3.5 · Spring AI · Ollama · MySQL · SSE**

> 帮我查一下从成都东站到天府广场的驾车路线和目的地天气，给小林写一封出行提醒，先让我预览。

TripMail 把地址、路线、天气和联系人信息整理为一封可核对的出行邮件。你可以检查收件人和正文，决定确认或取消。真实发送默认关闭。

[在线体验 TripMail](https://onglov.github.io/TripMail-Assistant/)　·　[运行 Java 服务](docs/运行与发布.md)　·　[查看草稿测试](src/test/java/com/cl/service/EmailWorkflowTest.java)

## 静态演示

点击 [在线演示](https://onglov.github.io/TripMail-Assistant/)，或打开 [demo/index.html](demo/index.html) 的本地副本，选择行程、时间和收件人，生成草稿。试着取消后换个时间，再生成并确认。页面使用预设路线、示意地图和模拟天气，所有交互都在浏览器内完成，无需登录，不调用模型或发送邮件。

![从行程选择到确认邮件的交互演示](docs/images/demo.png)

## Java 版如何处理一次请求

| 环节 | 实现 |
| --- | --- |
| 识别请求 | [ChatController](src/main/java/com/cl/controller/ChatController.java) 按关键词选择普通或带工具的 ChatClient，使用 Spring AI 接入本地 Ollama。 |
| 准备行程 | [EmailTools](src/main/java/com/cl/config/EmailTools.java) 调用地图与天气工具，解析地址、查询驾车路线和目的地天气。查询失败时返回对应提示。 |
| 预览与确认 | [EmailPreviewService](src/main/java/com/cl/service/EmailPreviewService.java) 按编号管理内存草稿，有效期 30 分钟。[预览接口](src/main/java/com/cl/controller/EmailPreviewController.java) 处理确认与取消。 |
| 流式反馈 | Reactor Flux 串联预设进度提示、模型响应和结束事件。页面通过 SSE 接收增量内容，并单独处理错误事件。 |

![本地 Spring Boot 对话页面](docs/images/local.png)

## 本地验证

安装 JDK 21 和 Maven 3.9，在项目根目录执行以下命令。草稿单元测试无需真实邮箱或外部 API。

```sh
mvn -B verify
java -jar target/tripmail-assistant-1.0-SNAPSHOT.jar
```

访问 http://127.0.0.1:8080/ 。模型、联系人与第三方服务需按[运行与发布说明](docs/运行与发布.md)配置。Java 版面向本机单人使用，只有 `demo/` 适合直接发布到静态站点。

第三方前端库的许可证随各库保留在 [static](src/main/resources/static/) 中。
