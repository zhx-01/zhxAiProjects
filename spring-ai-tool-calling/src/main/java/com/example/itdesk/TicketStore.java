package com.example.itdesk;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class TicketStore {

    private final Map<String, OwnedTicket> tickets = new HashMap<>();
    private final Map<UUID, DraftState> drafts = new HashMap<>();
    private int nextTicketId = 1003;

    public TicketStore() {
        Instant yesterday = Instant.now().minus(1, ChronoUnit.DAYS);
        tickets.put("IT-1001", new OwnedTicket("alice",
                new Ticket("IT-1001", "公司 VPN 无法连接", "登录时提示认证失败", "处理中", "网络组", yesterday)));
        tickets.put("IT-1002", new OwnedTicket("bob",
                new Ticket("IT-1002", "账户登录失败", "登录门户提示账户锁定", "处理中", "账号组", yesterday)));
    }

    public synchronized Optional<Ticket> findMyTicket(String owner, String ticketNo) {
        if (ticketNo != null && !ticketNo.isBlank()) {
            return Optional.ofNullable(tickets.get(ticketNo.strip().toUpperCase(Locale.ROOT)))
                    .filter(entry -> entry.owner().equals(owner))
                    .map(OwnedTicket::ticket);
        }
        return tickets.values().stream()
                .filter(entry -> entry.owner().equals(owner))
                .map(OwnedTicket::ticket)
                .max(Comparator.comparing(Ticket::createdAt).thenComparing(Ticket::ticketNo));
    }

    public synchronized TicketDraft prepareDraft(String owner, String title, String description) {
        String cleanTitle = requiredText(title, 80, "工单标题");
        String cleanDescription = requiredText(description, 1000, "工单描述");
        UUID id = UUID.randomUUID();
        var draft = new TicketDraft(id, cleanTitle, cleanDescription);
        drafts.put(id, new DraftState(owner, draft, null));
        return draft;
    }

    public synchronized Optional<Ticket> confirmDraft(String owner, UUID draftId) {
        DraftState state = drafts.get(draftId);
        if (state == null || !state.owner().equals(owner)) {
            return Optional.empty();
        }
        if (state.confirmedTicket() != null) {
            return Optional.of(state.confirmedTicket());
        }

        var draft = state.draft();
        var ticket = new Ticket("IT-" + nextTicketId++, draft.title(), draft.description(),
                "待受理", "待分配", Instant.now());
        tickets.put(ticket.ticketNo(), new OwnedTicket(owner, ticket));
        drafts.put(draftId, new DraftState(owner, draft, ticket));
        return Optional.of(ticket);
    }

    private static String requiredText(String value, int maxLength, String field) {
        if (value == null || value.isBlank() || value.strip().length() > maxLength) {
            throw new IllegalArgumentException(field + "需要填写，长度最多 " + maxLength + " 字符");
        }
        return value.strip();
    }

    public record Ticket(
            String ticketNo, String title, String description, String status,
            String assignee, Instant createdAt) {
    }

    public record TicketDraft(UUID draftId, String title, String description) {
    }

    private record OwnedTicket(String owner, Ticket ticket) {
    }

    private record DraftState(String owner, TicketDraft draft, Ticket confirmedTicket) {
    }
}
