package com.example.itdesk.rag.controller;

import com.example.itdesk.rag.dto.DocumentUploadResponse;
import com.example.itdesk.rag.service.DocumentIngestService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/knowledge/documents")
public class KnowledgeController {
    private final DocumentIngestService ingest;

    public KnowledgeController(DocumentIngestService ingest) {
        this.ingest = ingest;
    }

    @PostMapping(consumes = "multipart/form-data")
    public DocumentUploadResponse upload(@RequestParam MultipartFile file,
            @RequestParam String category, @RequestParam String source) {
        String name = file.getOriginalFilename();
        if (file.isEmpty() || name == null || !name.matches("[a-z0-9-]{1,60}[.]md")
                || !"vpn".equals(category) || !source.matches("[a-z0-9-]{1,40}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请检查 Markdown 文件名、分类和来源");
        }
        var book = DocumentIngestService.read(file.getResource());
        return ingest.replace(name, category, source, book.getText());
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String documentId) {
        ingest.delete(documentId);
    }
}
