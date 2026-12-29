package com.example.itdesk.sso;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// 可选的文章配图数据。只在管理模式读取，绝不写入任务历史或供评测器使用。
@RestController
@Profile("manage")
class ArticleExampleController {
    @GetMapping(value="/api/eval/example", produces=MediaType.APPLICATION_JSON_VALUE)
    byte[] example() throws IOException {
        var file = Path.of("data", "article-example.json");
        return Files.isRegularFile(file) ? Files.readAllBytes(file) : new byte[]{'{','}'};
    }
}
