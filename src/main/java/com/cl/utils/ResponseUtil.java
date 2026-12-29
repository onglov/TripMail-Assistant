package com.cl.utils;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@Data
public class ResponseUtil {
    // 业务状态码，例如 200 表示成功，404 表示未找到业务数据。
    private Integer code;
    // 简短状态文本，前端可据此判断或调试接口状态。
    private String msg;
    // 实际响应数据，可以是字符串、Map、列表或其他对象。
    private Object data;
}
