package com.example.itdesk.sso;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import static org.junit.jupiter.api.Assertions.*;
import static com.example.itdesk.sso.Eval.*;

@EnabledIfSystemProperty(named="live", matches="true")
class LiveEvalTest {
    static void checkConfig() {
        var missing = new ArrayList<String>();
        for (String key : List.of("DEEPSEEK_API_KEY","DASHSCOPE_API_KEY","DASHSCOPE_BASE_URL")) {
            String value = System.getenv(key);
            if (value == null || value.isBlank()) missing.add(key);
        }
        if (!missing.isEmpty()) throw new IllegalStateException("缺少环境变量 " + missing);
        String url = System.getenv("DASHSCOPE_BASE_URL");
        if (!url.startsWith("https://") || !url.matches(".*/compatible-mode/v1/?$") || url.contains("{"))
            throw new IllegalArgumentException("请使用百炼控制台提供的 HTTPS 兼容地址，末尾为 /compatible-mode/v1");
    }

    @Test void compare() throws Exception {
        checkConfig();
        int rounds = Integer.getInteger("rounds", 1);
        assertTrue(rounds > 0);
        String only = System.getProperty("sample", "");
        var samples = cases().stream().filter(c -> only.isEmpty() || c.id().equals(only)).toList();
        assertFalse(samples.isEmpty(), "找不到指定题号");
        var dir = Files.createDirectories(Path.of("target/eval", "run-"+System.currentTimeMillis()));
        System.out.println("评测目录 " + dir.toAbsolutePath());
        var rows = new ArrayList<Row>();
        try (var app = SpringApplication.run(SsoApplication.class, "--server.port=0",
                "--spring.docker.compose.enabled=false", "--sso.es.enabled=true")) {
            var desk = app.getBean(Desk.class);
            var calls = app.getBean(ModelCalls.class);
            for (int round = 1; round <= rounds; round++) {
                for (Case c : samples) {
                    // 轮换顺序，降低第一调用冷启动对同一组的影响。
                    var order = new ArrayList<>(List.of("basic", "off", "chat"));
                    Collections.rotate(order, (rows.size() / 3) % 3);
                    for (String mode : order) {
                        System.out.printf("第 %d 轮 %s %s%n",round,c.id(),mode);
                        var row = runOne(desk, calls, c, mode, round);
                        rows.add(row);
                        Files.writeString(dir.resolve("details.jsonl"), JSON.writeValueAsString(row)+"\n",
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                    }
                }
            }
        }
        var failures = new ArrayList<String>();
        String report = Report.build(rows, failures);
        Files.writeString(dir.resolve("report.md"),report);
        System.out.println(report);
        assertTrue(failures.isEmpty(), failures::toString);
    }
}
