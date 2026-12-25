package com.example.itdesk;

import java.util.Map;

import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.SystemPromptTemplate;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("itdesk.agents")
public record ItDeskAgentProfiles(String commonRules, Map<String, String> roles) {

    public Prompt createPrompt(String role, String question) {
        String roleRules = roles.get(role);
        if (roleRules == null) {
            throw new IllegalArgumentException("未知的 IT 支持角色：" + role);
        }

        var system = new SystemPromptTemplate(commonRules)
                .createMessage(Map.of("roleRules", roleRules));
        return new Prompt(system, new UserMessage(question));
    }
}
