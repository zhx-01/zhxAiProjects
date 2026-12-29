package com.example.itdesk.sso;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.assertj.core.api.Assertions.*;

class MediaTest {
    static MockMultipartFile file(String name) throws Exception {
        return new MockMultipartFile("file", name, "application/octet-stream",
            Files.readAllBytes(Path.of("samples", name)));
    }

    @Test void trustFileContentInsteadOfBrowserType() throws Exception {
        assertThat(Inputs.image(file("after.png")).getMimeType().toString()).isEqualTo("image/png");
        assertThatThrownBy(() -> Inputs.image(file("question.wav")))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void rejectDisguisedAudio() throws Exception {
        assertThat(Inputs.wave(file("question.wav"))).startsWith("data:audio/wav;base64,UklG");
        assertThatThrownBy(() -> Inputs.wave(file("before.png")))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test void readTruePageNumbersAndQuoteOnlySelectedPage() throws Exception {
        var pages = Manual.read(file("SSO-guide.pdf"), img -> { throw new AssertionError(); });
        assertThat(pages).hasSize(2);
        var chosen = Manual.find(pages, "重新登录失败 SSO-401");
        assertThat(chosen.getFirst().getId()).isEqualTo("pdf-2-1");
        assertThat(chosen.getFirst().getText()).contains("发生时间");
        assertThat(Desk.cited("请提交工单 [pdf-2-1]", chosen)).containsExactly("SSO-guide.pdf · 第 2 页");
        assertThat(Desk.cited("请提交工单 [pdf-99-1]", chosen)).isEmpty();
    }

    @Test void chunkKeepsTailAndOverlaps() {
        var parts = Manual.split("a".repeat(800) + "末尾");
        assertThat(parts).hasSize(2);
        assertThat(parts.getLast()).isEqualTo("a".repeat(80)+"末尾");
    }

    @Test void noFallbackToAnotherCode() throws Exception {
        var pages = Manual.read(file("SSO-guide.pdf"), img -> "");
        assertThat(Manual.find(pages, "SSO-999")).isEmpty();
    }

    @Test void differentSessionsHaveDifferentKeys() {
        assertThat(MultiController.key("alice","one")).isNotEqualTo(MultiController.key("ops","one"))
            .isNotEqualTo(MultiController.key("alice","two"));
        assertThatThrownBy(() -> MultiController.key("alice","../x")).isInstanceOf(IllegalArgumentException.class);
    }
}
