package com.cl;


import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class AppStart {
    /**
     * Spring Boot 应用主入口。
     * 启动后会自动扫描 com.cl 包下的 Controller、Service、Component 等 Bean，
     * 并加载 application.properties 中配置的 Ollama、数据库、邮件等运行参数。
     */
    public static void main(String[] args) {
        SpringApplication.run(AppStart.class, args);
    }
}
