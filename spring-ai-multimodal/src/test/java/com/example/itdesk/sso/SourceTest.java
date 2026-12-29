package com.example.itdesk.sso;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import static org.assertj.core.api.Assertions.assertThat;

class SourceTest {
    @Test void showOnlyCitedTextFromThisTurn() {
        var login = new Document("login", "[login] 重新登录。", Map.of("file", "sso-login.md"));
        var other = new Document("account", "[account] 申请延期。", Map.of("file", "sso-account.md"));
        var refs = Desk.references(List.of(login, other), List.of("sso-login.md"));
        assertThat(refs).containsOnlyKeys("login");
        assertThat(refs.get("login")).isEqualTo("重新登录。");
        assertThat(Desk.references(List.of(login), List.of("sso-admin.md"))).isEmpty();
    }
}
