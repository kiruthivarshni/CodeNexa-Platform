package com.codenexa.analysis;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/enhancements")
public class EnhancementController {

    private final EnhancementService service;

    public EnhancementController(EnhancementService service) {
        this.service = service;
    }

    @PostMapping("/runs/{runId}")
    public Map<String, Object> generate(Authentication auth, @PathVariable("runId") long runId,
                                        @RequestParam("path") String path) {
        return service.generate(auth.getName(), runId, path);
    }

    @GetMapping("/runs/{runId}")
    public List<Map<String, Object>> list(Authentication auth, @PathVariable("runId") long runId) {
        return service.list(auth.getName(), runId);
    }

    @PostMapping("/{id}/decision")
    public void decide(Authentication auth, @PathVariable("id") long id, @RequestParam("accept") boolean accept) {
        service.decide(auth.getName(), id, accept);
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<byte[]> file(Authentication auth, @PathVariable("id") long id) {
        return attachment(service.file(auth.getName(), id));
    }

    @GetMapping("/runs/{runId}/zip")
    public ResponseEntity<byte[]> zip(Authentication auth, @PathVariable("runId") long runId) {
        return attachment(service.zip(auth.getName(), runId));
    }

    private static ResponseEntity<byte[]> attachment(byte[] body) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE, "application/octet-stream")
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment").body(body);
    }
}
