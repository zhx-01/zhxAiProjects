package com.example.itdesk.sso;

import java.util.*;
import java.io.*;
import org.apache.pdfbox.pdmodel.*;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

class FlowTest {
    @Test void onlyTheQuotedBlockOnTheSamePageIsReturned() {
        var meta = Map.<String,Object>of("file", "guide.pdf · 第 2 页");
        var docs = List.of(new Document("pdf-2-1","[pdf-2-1] 前文",meta),
                           new Document("pdf-2-2","[pdf-2-2] 引用段",meta));
        assertThat(Desk.quoted(docs, "回答 [pdf-2-2]"))
            .containsExactly(entry("pdf-2-2","引用段"));
    }

    @Test void emptyPageIsRenderedAndOcrKeepsItsPage() throws Exception {
        try (var pdf = new PDDocument(); var out = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.save(out);
            var file = new MockMultipartFile("documents","scan.pdf","application/pdf",out.toByteArray());
            var pages = Manual.read(file, media -> {
                assertThat(media.getMimeType().toString()).isEqualTo("image/png");
                return "扫描页 SSO-401";
            });
            assertThat(pages.getFirst().getMetadata()).containsEntry("ocr",true).containsEntry("page",1);
        }
    }

    @Test void newerPictureWinsButBothArePreserved() {
        var before = new Bailian.ErrorInfo("报销系统","SSO-403","无权限",null);
        var after = new Bailian.ErrorInfo("报销系统","SSO-401","重试失败",null);
        var report = new Bailian.Report(List.of(before,after),"错误码变化");
        var q = MultiController.compose("接下来呢？","我试过了",report);
        assertThat(q).contains("我试过了","SSO-403","SSO-401").doesNotContain("null");
        assertThat(Retrieval.code(q)).isEqualTo("SSO-401");
    }

    @Test void rejectConflictingCodesBeforeSearch() {
        var shot = new Bailian.ErrorInfo("报销系统","SSO-401","重试失败",null);
        var report = new Bailian.Report(List.of(shot),null);
        assertThatThrownBy(() -> MultiController.compose("","语音说 SSO-404",report))
            .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("核对");
    }
}
