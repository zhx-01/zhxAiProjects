package com.example.itdesk;

import org.springframework.ai.tool.annotation.Tool;

public class ServiceDeskInfoTools {

    @Tool(name = "get_service_desk_hours", description = "查询企业 IT 服务台的人工支持时间")
    public String getServiceDeskHours() {
        return "人工支持时间为工作日 09:00–18:00。";
    }
}
