package com.example.itdesk.sso;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import static org.assertj.core.api.Assertions.*;

class Bm25Test {
    @Test void permissionFiltersStayOutsideScoring() {
        var query = Bm25.request("SSO-401", Scope.EMPLOYEE);
        var bool = (Map<?, ?>) ((Map<?, ?>) query.get("query")).get("bool");
        assertThat(bool.get("filter")).isEqualTo(List.of(
            Map.of("term", Map.of("category", "SSO")),
            Map.of("term", Map.of("state", "ACTIVE")),
            Map.of("terms", Map.of("audience", List.of("EMPLOYEE")))));
        assertThat(bool.get("must").toString()).contains("match", "content", "SSO-401");
        assertThat(Bm25.request("SSO-900", Scope.ADMIN).toString()).contains("EMPLOYEE", "ADMIN", "ACTIVE");
    }

    @Test void retainEsRankAndRejectForeignIds() {
        var login = new Document("login", "[login] 登录状态失效", Map.of(
            "category", "SSO", "audience", "EMPLOYEE", "state", "ACTIVE"));
        var admin = new Document("admin", "[admin] 管理员", Map.of(
            "category", "SSO", "audience", "ADMIN", "state", "ACTIVE"));
        var issue = new Document("issue", "[issue] SSO-401", login.getMetadata());
        var hits = List.of(new Bm25.Hit("admin", 8), new Bm25.Hit("unknown", 7),
            new Bm25.Hit("issue", 5), new Bm25.Hit("login", 4));
        assertThat(Bm25.resolve(hits, List.of(login, admin, issue), Scope.EMPLOYEE))
            .containsExactly(issue, login);
    }

    @Test void lexicalOverlapCannotSubstituteForAnUnknownCode() {
        var other = new Document("admin", "SSO-900 认证记录", Map.of());
        assertThat(Retrieval.prioritize(List.of(other), "SSO-099")).isEmpty();
    }

    @Test void bm25AndExactMatchContributeOnceEach() {
        var login = new Document("login", "登录状态失效", Map.of());
        var issue = new Document("issue", "SSO-401", Map.of());
        var scores = Retrieval.fuse(List.of(List.of(login), List.of(login),
            List.of(issue, login), List.of(issue)));
        assertThat(scores.get("issue")).isCloseTo(2.0 / 61, within(1e-9));
        assertThat(scores.get("login")).isCloseTo(2.0 / 61 + 1.0 / 62, within(1e-9));
        assertThat(Retrieval.prioritize(List.of(login, issue), "SSO-401"))
            .containsExactly(issue, login);
    }
}
