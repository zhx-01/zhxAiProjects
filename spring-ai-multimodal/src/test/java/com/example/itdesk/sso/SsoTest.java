package com.example.itdesk.sso;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import static org.assertj.core.api.Assertions.*;

class SsoTest {
    private final Document login = doc("login", "登录失效", "EMPLOYEE", "ACTIVE");
    private final Document issue = doc("troubleshooting", "SSO-401", "EMPLOYEE", "ACTIVE");
    private final Document admin = doc("admin", "SSO-401", "ADMIN", "ACTIVE");
    private final Document old = doc("login-old", "SSO-401", "EMPLOYEE", "RETIRED");
    private Document doc(String id, String text, String audience, String state) {
        return new Document(id, text, Map.of("audience", audience, "state", state,
                "category", "SSO", "file", id + ".md"));
    }

    @Test void filterBothRoutes() {
        var all = List.of(login, issue, admin, old);
        assertThat(all.stream().filter(Scope.EMPLOYEE::allows)).containsExactly(login, issue);
        assertThat(all.stream().filter(Scope.ADMIN::allows)).containsExactly(login, issue, admin);
        assertThat(Scope.EMPLOYEE.filter()).contains("EMPLOYEE", "ACTIVE", "SSO");
    }

    @Test void fusionAndStableRerank() {
        var scores = Retrieval.fuse(List.of(List.of(login, issue), List.of(login, issue), List.of(issue)));
        assertThat(scores.keySet()).containsExactlyInAnyOrder("login", "troubleshooting");
        assertThat(scores.get("troubleshooting")).isCloseTo(2.0/62 + 1.0/61, within(1e-9));
        assertThat(Retrieval.prioritize(List.of(login, issue), "SSO-401")).containsExactly(issue, login);
        assertThat(Retrieval.prioritize(List.of(login, issue), "")).containsExactly(login, issue);
    }

    @Test void onlyActualCitations() {
        assertThat(Desk.cited("重新登录。[login] [login]", List.of(login,issue))).containsExactly("login.md");
        assertThat(Desk.cited("无效 [admin]", List.of(login))).isEmpty();
        assertThat(Desk.cited("无引用", List.of(login))).isEmpty();
        assertThat(Desk.cited("[login] [x]", List.of(login))).isEmpty();
    }

    @Test void exactCodeBoundary() {
        assertThat(Retrieval.code("错误 sso-401，请协助")).isEqualTo("SSO-401");
        assertThat(Retrieval.code("SSO-4010")).isEmpty();
        assertThat(Retrieval.code("SSO-401X")).isEmpty();
    }
}
