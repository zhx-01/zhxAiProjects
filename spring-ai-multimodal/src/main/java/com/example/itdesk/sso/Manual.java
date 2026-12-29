package com.example.itdesk.sso;

import java.io.*;
import java.util.*;
import java.util.function.Function;
import javax.imageio.ImageIO;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.ai.content.Media;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.reader.pdf.config.PdfDocumentReaderConfig;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.multipart.MultipartFile;
import static com.example.itdesk.sso.Inputs.require;

// 用户附件只在会话内检索。每一块都保留原文件名、物理页码和本页块号。
final class Manual extends PagePdfDocumentReader implements AutoCloseable {
    private Manual(byte[] bytes) {
        super(new ByteArrayResource(bytes), PdfDocumentReaderConfig.builder()
            .withPagesPerDocument(1).build());
    }
    public void close() throws IOException { document.close(); }

    static List<Document> read(MultipartFile file, Function<Media,String> ocr) throws IOException {
        String name = Objects.toString(file.getOriginalFilename(), "manual.pdf")
            .replaceAll("[^\\p{L}\\p{N}._ -]", "_");
        require(name.length() <= 100, "PDF 文件名过长");
        try (var pdf = new Manual(file.getBytes())) {
            int count = pdf.document.getNumberOfPages();
            require(count > 0 && count <= 20, "每份 PDF 限 1 至 20 页");
            var text = new HashMap<Integer,String>();
            for (Document page : pdf.get()) {
                int n = ((Number) page.getMetadata().get(METADATA_START_PAGE_NUMBER)).intValue();
                // 布局提取会生成大量占位空格。先规整空白，避免把一段正文拆成两块。
                String clean = Objects.toString(page.getText(), "")
                    .replaceAll("\\h+", " ").replaceAll(" *\\R+ *", "\n").strip();
                text.put(n, clean);
            }
            var docs = new ArrayList<Document>();
            int scans = 0;
            for (int page = 1; page <= count; page++) {
                String body = text.getOrDefault(page, "");
                boolean scanned = body.isBlank();
                if (scanned) {
                    require(++scans <= 2, "扫描页超过 2 页，请先做 OCR");
                    body = ocr.apply(pdf.render(page)).strip();
                    if (body.isEmpty()) continue;
                }
                require(body.length() <= 12000, "单页文字过多，请拆分文档");
                int part = 0;
                for (String piece : split(body)) {
                    String id = "pdf-" + page + "-" + (++part);
                    var meta = Map.<String,Object>of("file", name + " · 第 " + page + " 页",
                        "page", page, "ocr", scanned);
                    docs.add(new Document(id, "[" + id + "] " + piece, meta));
                }
                require(docs.size() <= 90, "文档过长，请拆分后上传");
            }
            require(!docs.isEmpty(), "PDF 未识别到正文");
            return List.copyOf(docs);
        }
    }

    private Media render(int page) throws IOException {
        // PDFBox 渲染从 0 开始，用户看到的页码从 1 开始。
        var box = document.getPage(page - 1).getCropBox();
        float scale = Math.min(2f, 1800f / Math.max(box.getWidth(), box.getHeight()));
        var image = new PDFRenderer(document).renderImage(page - 1, scale);
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return new Media(MimeTypeUtils.IMAGE_PNG, new ByteArrayResource(out.toByteArray()));
    }

    static List<String> split(String text) {
        var parts = new ArrayList<String>();
        for (int start = 0; start < text.length(); start += 720) {
            int end = Math.min(start + 800, text.length());
            parts.add(text.substring(start, end));
            if (end == text.length()) break; // 最后一块不重复切
        }
        return parts;
    }

    // 小型私有附件用相邻双字匹配。长文档只取前两块，绝不写入共享索引。
    static List<Document> find(List<Document> pieces, String question) {
        String code = Retrieval.code(question);
        var terms = new HashSet<String>();
        for (int i = 1; i < question.length(); i++) {
            terms.add(question.substring(i - 1, i + 1));
        }
        var scores = new LinkedHashMap<Document,Long>();
        for (Document d : pieces) {
            var body = d.getText();
            if (!code.isEmpty() && !Retrieval.matches(d, code)) continue;
            long hits = terms.stream().filter(body::contains).count();
            if (hits > 0 || pieces.size() <= 2 || !code.isEmpty()) scores.put(d, hits);
        }
        return scores.entrySet().stream()
            .sorted(Map.Entry.<Document,Long>comparingByValue().reversed())
            .limit(2).map(Map.Entry::getKey).toList();
    }
}
