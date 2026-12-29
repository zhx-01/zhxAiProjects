package com.example.itdesk.sso;

import java.io.IOException;
import java.util.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.ai.content.Media;
import org.springframework.ai.document.Document;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.*;
import static com.example.itdesk.sso.Inputs.require;

@RestController
@RequestMapping("/api/multimodal")
class MultiController {
    private final Desk desk;
    private final Bailian cloud;

    MultiController(Desk desk, Bailian cloud) {
        this.desk = desk;
        this.cloud = cloud;
    }

    record State(List<String> past, List<Document> pages) {}
    record Result(String transcript, Bailian.Report vision, List<String> pages, Desk.Reply reply) {}

    @GetMapping("/csrf")
    Map<String,String> csrf(CsrfToken token, Authentication user) {
        return Map.of("token", token.getToken(), "user", user.getName());
    }

    static String key(String name, String id) {
        require(id.matches("[a-zA-Z0-9_-]{1,64}"), "会话编号无效");
        return "media:" + name + ":" + id;
    }

    @PostMapping("/reset")
    void reset(@RequestParam String conversationId, Authentication auth, HttpSession session) {
        session.removeAttribute(key(auth.getName(), conversationId));
    }

    @PostMapping(value = "/chat", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Result chat(@RequestParam String conversationId,
                @RequestParam(defaultValue = "") String question,
                @RequestParam(required = false) List<MultipartFile> images,
                @RequestParam(required = false) List<MultipartFile> documents,
                @RequestParam(required = false) List<MultipartFile> audio,
                Authentication auth, HttpSession session) throws IOException {
        String key = key(auth.getName(), conversationId);
        State old = (State) session.getAttribute(key);
        if (old == null) {
            require(Collections.list(session.getAttributeNames()).stream()
                .filter(k -> k.startsWith("media:")).count() < 8, "会话过多，请先清空旧会话");
            old = new State(List.of(), List.of());
        }
        require(question.length() <= 500, "问题最多 500 字");
        require(images == null || images.size() <= 3, "最多上传三张截图");
        require(documents == null || documents.size() == 1, "每轮限一份 PDF");
        require(audio == null || audio.size() == 1, "每轮限一段语音");
        require(!question.isBlank() || images != null || audio != null || documents != null,
            "请输入问题或选择附件");

        // 先验证本地输入，再发起有费用的模型请求。
        var pictures = new ArrayList<Media>();
        if (images != null) for (var file : images) pictures.add(Inputs.image(file));
        String wav = audio == null ? null : Inputs.wave(audio.getFirst());
        var pages = documents == null ? old.pages() : readPdf(documents.getFirst());
        String transcript = wav == null ? "" : cloud.transcribe(wav);
        var report = pictures.isEmpty() ? null : cloud.inspect(pictures);
        String query = compose(question, transcript, report);
        Scope scope = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))
            ? Scope.ADMIN : Scope.EMPLOYEE;
        var reply = desk.chat(query, scope, old.past(), pages);

        // 只留下提问、转写和截图字段，不保存音频及图像。附件可供同一会话追问。
        var past = new ArrayList<>(old.past());
        if ("ok".equals(reply.status())) past.add(query);
        if (past.size() > 3) past.removeFirst();
        session.setAttribute(key, new State(List.copyOf(past), pages));
        var names = pages.stream().map(d -> d.getMetadata().get("file").toString()).distinct().toList();
        return new Result(transcript, report, names, reply);
    }

    private List<Document> readPdf(MultipartFile file) {
        try {
            return Manual.read(file, cloud::ocr);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("PDF 解析或扫描页识别失败，请检查加密状态、文件及模型配置");
        }
    }

    static String compose(String question, String transcript, Bailian.Report report) {
        // 只比较每种输入里首个完整编号。出现分歧时先核对，不让检索器替用户做选择。
        var codes = new LinkedHashSet<String>();
        codes.add(Retrieval.code(question));
        codes.add(Retrieval.code(transcript));
        if (report != null) {
            String latest = report.screenshots().getLast().errorCode();
            codes.add(Retrieval.code(Objects.toString(latest, "")));
        }
        codes.remove("");
        require(codes.size() <= 1, "文字、语音或最新截图中的错误码不一致，请核对后重试");
        var parts = new ArrayList<String>();
        if (!question.isBlank()) parts.add(question.strip());
        if (!transcript.isBlank()) parts.add("语音：" + transcript);
        if (report != null) {
            // 保留页面顺序供比较。当前故障取最新截图，避免首次报错遮盖后续错误。
            var shots = report.screenshots();
            var latest = shots.getLast();
            if (latest.errorCode() != null) parts.add("最新错误码：" + latest.errorCode());
            int n = 0;
            for (var shot : shots) {
                var fields = new ArrayList<String>();
                for (String item : new String[]{shot.systemName(), shot.errorMessage(),
                        shot.errorCode(), shot.occurredAt()}) {
                    if (item != null && !item.isBlank()) fields.add(item);
                }
                parts.add("图" + (++n) + "：" + String.join("，", fields));
            }
        }
        if (parts.isEmpty()) parts.add("请概括这份 SSO 手册的处理步骤，标注页码。");
        String query = String.join("\n", parts);
        require(query.length() <= 2000, "识别内容过长，请缩小截图范围");
        return query;
    }
}

@RestControllerAdvice
class ApiErrors {
    @ExceptionHandler({IllegalArgumentException.class, IOException.class, MultipartException.class})
    ResponseEntity<?> bad(Exception e) {
        String message = e instanceof IllegalArgumentException ? e.getMessage()
            : "请检查文件格式和大小（单文件 8 MB，合计 22 MB）";
        return ResponseEntity.badRequest().body(Map.of("error", message));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unavailable(Exception e) {
        // 服务端日志和网页都不输出密钥、附件与云端原始报错。
        System.err.println("Service failure: " + e.getClass().getSimpleName());
        return ResponseEntity.status(502).body(Map.of("error", "请求失败，请检查云端模型、额度、网络及检索服务"));
    }
}
