package com.example.itdesk.rag.service;

import java.util.*;
import com.example.itdesk.rag.dto.SourceReference;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import java.nio.charset.StandardCharsets;
import static org.assertj.core.api.Assertions.assertThat;

class RagDemoTest {
    private final SourceReference ref = new SourceReference("S1", "vpn-handbook", "vpn-handbook.md",
            "VPN 认证失败", "123", 0.75, "先检查企业账号。");
    private final Map<String, SourceReference> sources = Map.of("S1", ref);

    @Test void keepsRuleWithCondition() throws Exception {
        var md = new ClassPathResource("kb/vpn-handbook.md").getContentAsString(StandardCharsets.UTF_8);
        var docs = DocumentIngestService.split("vpn-handbook", "vpn-handbook.md", "vpn", "itdesk", md);
        assertThat(docs).hasSize(3);
        assertThat(docs.getLast().getText()).contains("Mac 更新后", "连续认证失败五次", "十五分钟", "客户端错误码");
        assertThat(docs.getLast().getMetadata()).containsEntry("section", "VPN 认证失败")
                .containsEntry("category", "vpn").containsEntry("chunkIndex", 3);
    }

    @Test void deduplicates() {
        assertThat(RagChatService.resolve("先查账号。[S1] 再确认账号。[S1]", sources).sources()).containsExactly(ref);
    }

    @Test void rejectsBadSources() {
        for (String answer : List.of("没有引用", "NO_EVIDENCE", "检查账号[S1]。回退系统[S99]。")) {
            var result = RagChatService.resolve(answer, sources);
            assertThat(result.status()).isEqualTo("no_evidence");
            assertThat(result.sources()).isEmpty();
        }
    }
}
