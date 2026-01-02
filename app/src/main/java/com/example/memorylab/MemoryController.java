package com.example.memorylab;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/memory")
public class MemoryController {

    private final MemoryLoadService memoryLoadService;

    public MemoryController(MemoryLoadService memoryLoadService) {
        this.memoryLoadService = memoryLoadService;
    }

    @GetMapping("/start")
    public ResponseEntity<Map<String, Object>> start(@RequestParam(name = "mode", defaultValue = "A") String modeParam) {
        MemoryMode mode = switch (modeParam.toUpperCase()) {
            case "A" -> MemoryMode.A_LEAKY;
            case "B" -> MemoryMode.B_RELEASABLE;
            default -> throw new IllegalArgumentException("Unknown mode: " + modeParam);
        };

        memoryLoadService.start(mode);

        return ResponseEntity.ok(Map.of(
                "status", "started",
                "mode", mode.name(),
                "leakyRunning", memoryLoadService.isLeakyRunning(),
                "releasableRunning", memoryLoadService.isReleasableRunning(),
                "leakyChunks", memoryLoadService.getLeakyChunks(),
                "releasableChunks", memoryLoadService.getReleasableChunks()
        ));
    }

    @GetMapping("/stop")
    public ResponseEntity<Map<String, Object>> stop() {
        memoryLoadService.stopAll();
        return ResponseEntity.ok(Map.of(
                "status", "stopped",
                "leakyRunning", memoryLoadService.isLeakyRunning(),
                "releasableRunning", memoryLoadService.isReleasableRunning(),
                "leakyChunks", memoryLoadService.getLeakyChunks(),
                "releasableChunks", memoryLoadService.getReleasableChunks()
        ));
    }

    @GetMapping("/burst")
    public ResponseEntity<Map<String, Object>> burst(
            @RequestParam(name = "chunks", defaultValue = "10") int chunks
    ) {
        long allocated = memoryLoadService.burstAllocateToLeaky(chunks);
        return ResponseEntity.ok(Map.of(
                "status", "burst-completed",
                "requestedChunks", chunks,
                "allocatedChunks", allocated,
                "leakyChunks", memoryLoadService.getLeakyChunks(),
                "releasableChunks", memoryLoadService.getReleasableChunks()
        ));
    }
}
