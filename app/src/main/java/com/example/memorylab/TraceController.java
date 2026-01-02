package com.example.memorylab;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/trace")
public class TraceController {

    private final TraceDemoService traceDemoService;

    public TraceController(TraceDemoService traceDemoService) {
        this.traceDemoService = traceDemoService;
    }

    @GetMapping("/demo")
    public ResponseEntity<Map<String, Object>> runDemo(
            @RequestParam(name = "stepOneMs", defaultValue = "80") long stepOneMs,
            @RequestParam(name = "stepTwoMs", defaultValue = "120") long stepTwoMs,
            @RequestParam(name = "nestedMs", defaultValue = "40") long nestedMs
    ) {
        String result = traceDemoService.runDemoCallGraph(stepOneMs, stepTwoMs, nestedMs);
        return ResponseEntity.ok(Map.of(
                "status", "ok",
                "result", result,
                "stepOneMs", stepOneMs,
                "stepTwoMs", stepTwoMs,
                "nestedMs", nestedMs
        ));
    }
}
