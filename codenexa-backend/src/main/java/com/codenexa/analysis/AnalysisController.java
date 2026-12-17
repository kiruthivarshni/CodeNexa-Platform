package com.codenexa.analysis;

import java.util.List;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/analysis")
public class AnalysisController {

    private final AnalysisService service;

    private final AiExplanationService ai;

    public AnalysisController(AnalysisService service, AiExplanationService ai) {
        this.service = service;
        this.ai = ai;
    }

    @PostMapping("/projects/{projectId}/versions/{number}")
    public Map<String, Object> analyze(Authentication auth, @PathVariable("projectId") Long projectId,
                                       @PathVariable("number") int number) {
        return service.analyze(auth.getName(), projectId, number);
    }

    @GetMapping("/projects/{projectId}/runs")
    public List<Map<String, Object>> history(Authentication auth, @PathVariable("projectId") Long projectId) {
        return service.history(auth.getName(), projectId);
    }

    @GetMapping("/runs/{runId}")
    public Map<String, Object> run(Authentication auth, @PathVariable("runId") long runId) {
        return service.run(auth.getName(), runId);
    }

    @GetMapping("/runs/{runId}/source")
    public Map<String, Object> source(Authentication auth, @PathVariable("runId") long runId,
                                      @RequestParam("path") String path) {
        return service.source(auth.getName(), runId, path);
    }

    @PostMapping("/issues/{issueId}/explain")
    public Map<String, Object> explain(Authentication auth, @PathVariable("issueId") long issueId) {
        return ai.explain(auth.getName(), issueId);
    }

    @GetMapping("/compare")
    public Map<String, Object> compare(Authentication auth, @RequestParam("base") long base,
                                       @RequestParam("target") long target) {
        return service.compare(auth.getName(), base, target);
    }
}
