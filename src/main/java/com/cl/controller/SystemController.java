package com.cl.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
public class SystemController {

    /**
     * 访问系统根路径时返回聊天工作台首页。
     *
     * @return Thymeleaf 模板名称，对应 templates/index.html
     */
    @RequestMapping("/")
    public String goIndex() {
        // 返回 templates/index.html，让 Thymeleaf 渲染单页聊天工作台首页。
        return "index";
    }
}
