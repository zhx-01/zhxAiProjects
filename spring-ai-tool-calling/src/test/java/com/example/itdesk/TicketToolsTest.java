package com.example.itdesk;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TicketToolsTest {

    @Test
    void repeatedDraftCallsReuseTheFirstDraftAndAnotherChatStartsEmpty() {
        var tickets = new TicketStore();
        var tools = new TicketTools("alice", tickets);

        var first = tools.prepareTicket("VPN 认证失败", "Windows 11 提示认证失败");
        var repeated = tools.prepareTicket("重复的草稿", "第二次工具调用");

        assertThat(repeated).isEqualTo(first);
        assertThat(tools.draft()).isEqualTo(first);
        assertThat(new TicketTools("alice", tickets).draft()).isNull();
    }
}
