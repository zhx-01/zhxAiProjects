package com.example.itdesk;

import java.util.Map;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
public class ItDeskPrompt {

    private final Message systemMessage;

    public ItDeskPrompt(
            @Value("classpath:prompts/it-desk.st") Resource resource,
            @Value("${itdesk.prompt.desk-name}") String deskName,
            @Value("${itdesk.prompt.handoff}") String handoff) {
        systemMessage = new SystemPromptTemplate(resource).createMessage(
                Map.of("deskName", deskName, "handoff", handoff));
    }

    public Prompt create(String question, String version) {
        var employeeMessage = new UserMessage(question);
        if ("v1".equals(version)) {
            return new Prompt(systemMessage, employeeMessage);
        }

        return new Prompt(
                systemMessage,
                new UserMessage("公司 Wi-Fi 总是掉线。"),
                new AssistantMessage("""
                        请先确认三个信息。
                        1. 掉线的是哪种设备，使用什么操作系统？
                        2. 是只有这台设备掉线，还是附近同事也遇到同样问题？
                        3. 掉线时 Wi-Fi 图标会断开吗？有无脱敏后的报错？
                        """),
                employeeMessage);
    }
}
