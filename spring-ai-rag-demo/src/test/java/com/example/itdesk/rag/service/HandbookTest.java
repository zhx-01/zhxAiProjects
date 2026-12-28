package com.example.itdesk.rag.service;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;

class HandbookTest {
    @Test void readBundledAndUploadedHandbooksIdentically() throws Exception {
        var file = new ClassPathResource("kb/vpn-handbook.md");
        var upload = new MockMultipartFile("file", "vpn-handbook.md", "text/markdown", file.getInputStream());
        var book = DocumentIngestService.read(file);
        assertThat(book.getText()).startsWith("# 企业 IT 服务台").isEqualTo(
                DocumentIngestService.read(upload.getResource()).getText());
        var docs = DocumentIngestService.split("vpn-handbook", "vpn-handbook.md", "vpn", "itdesk", book.getText());
        assertThat(docs.stream().map(d -> d.getMetadata().get("section")).toList())
                .isEqualTo(List.of("申请 VPN 权限", "首次连接 VPN", "VPN 认证失败"));
        assertThat(docs.stream().map(d -> d.getId())).doesNotHaveDuplicates();
    }
}
