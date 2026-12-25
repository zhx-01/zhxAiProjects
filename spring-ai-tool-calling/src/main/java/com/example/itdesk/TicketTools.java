package com.example.itdesk;

import com.example.itdesk.TicketStore.Ticket;
import com.example.itdesk.TicketStore.TicketDraft;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

public class TicketTools {

    private final String owner;
    private final TicketStore tickets;
    private TicketDraft draft;

    public TicketTools(String owner, TicketStore tickets) {
        this.owner = owner;
        this.tickets = tickets;
    }

    @Tool(name = "find_my_ticket", description = "查询当前员工自己的 IT 工单状态和处理人")
    public TicketLookup findMyTicket(
            @ToolParam(description = "准确工单号，例如 IT-1001。查询自己的最近工单时可以留空", required = false)
            String ticketNo) {
        return tickets.findMyTicket(owner, ticketNo)
                .map(ticket -> new TicketLookup(true, ticket, "已找到工单"))
                .orElseGet(() -> new TicketLookup(false, null, "没有找到你有权查看的工单"));
    }

    @Tool(name = "prepare_ticket", description = "根据用户提供的故障信息准备待确认的 IT 工单草稿")
    public synchronized TicketDraft prepareTicket(
            @ToolParam(description = "简短故障标题，最多 80 字符") String title,
            @ToolParam(description = "用户提供的设备和故障现象等，最多 1000 字符") String description) {
        if (draft == null) {
            draft = tickets.prepareDraft(owner, title, description);
        }
        return draft;
    }

    public synchronized TicketDraft draft() {
        return draft;
    }

    public record TicketLookup(boolean found, Ticket ticket, String message) {
    }
}
