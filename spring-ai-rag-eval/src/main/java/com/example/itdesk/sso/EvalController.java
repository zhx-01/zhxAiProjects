package com.example.itdesk.sso;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/eval")
class EvalController {
    private final Workbench board;
    EvalController(Workbench board) { this.board=board; }
    @GetMapping("/dataset") Workbench.Dataset dataset() { return board.dataset(); }
    @PutMapping("/dataset") Workbench.Dataset save(@RequestBody Workbench.Dataset body) throws IOException {
        return board.save(body);
    }
    @GetMapping("/runs") List<Workbench.Task> runs() { return board.list(); }
    @PostMapping("/runs") Workbench.Task start(@RequestBody Workbench.Start body) throws IOException {
        return board.start(body);
    }
    @GetMapping("/runs/{id}") Workbench.Task task(@PathVariable String id) { return board.get(id); }
    @PostMapping("/runs/{id}/cancel") Workbench.Task cancel(@PathVariable String id) { return board.cancel(id); }
    @GetMapping("/runs/{id}/files/{name}") ResponseEntity<byte[]> download(
            @PathVariable String id,@PathVariable String name) throws IOException {
        var path=board.file(id,name);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header("Content-Disposition","attachment; filename=\""+id+"-"+name+"\"")
            .body(Files.readAllBytes(path));
    }
    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<Map<String,String>> invalid(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("message",e.getMessage()));
    }
}
