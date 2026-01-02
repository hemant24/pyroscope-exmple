package com.example.memorylab;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class MemoryLoadService {

    private static final Logger log = LoggerFactory.getLogger(MemoryLoadService.class);

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    private final List<byte[]> leakyList = new ArrayList<>();
    private final List<byte[]> releasableList = new ArrayList<>();

    private ScheduledFuture<?> leakyTask;
    private ScheduledFuture<?> releasableTask;

    private final AtomicBoolean leakyRunning = new AtomicBoolean(false);
    private final AtomicBoolean releasableRunning = new AtomicBoolean(false);

    private static final int CHUNK_SIZE_BYTES = 100 * 1024 * 1024; // 100 MB
    private static final long PERIOD_SECONDS = 1L;

    private final AtomicLong totalAllocatedBytes = new AtomicLong(0L);

    public synchronized void start(MemoryMode mode) {
        log.info("[memory-load] start requested for mode={}", mode);
        switch (mode) {
            case A_LEAKY -> startLeaky();
            case B_RELEASABLE -> startReleasable();
        }
    }

    public synchronized void stopAll() {
        stopLeaky(false);
        stopReleasable(true);
    }

    public synchronized long burstAllocateToLeaky(int chunks) {
        if (chunks <= 0) {
            return 0L;
        }
        log.info("[memory-load] burst allocate requested: chunks={} chunkBytes={}", chunks, CHUNK_SIZE_BYTES);
        for (int i = 0; i < chunks; i++) {
            byte[] chunk = new byte[(int) CHUNK_SIZE_BYTES];
            leakyList.add(chunk);
            logAllocated("A_LEAKY_BURST");
        }
        return chunks;
    }

    private void startLeaky() {
        if (leakyRunning.get()) {
            log.info("[memory-load] leaky task already running, ignoring start");
            return;
        }
        leakyRunning.set(true);
        log.info("[memory-load] starting leaky scheduler with periodSeconds={} chunkBytes={}",
                PERIOD_SECONDS, CHUNK_SIZE_BYTES);
        leakyTask = scheduler.scheduleAtFixedRate(() -> {
            log.info("[memory-load] leaky tick started");
            byte[] chunk = new byte[CHUNK_SIZE_BYTES];
            leakyList.add(chunk);
            logAllocated("A_LEAKY");
        }, 0, PERIOD_SECONDS, TimeUnit.SECONDS);
    }

    private void startReleasable() {
        if (releasableRunning.get()) {
            log.info("[memory-load] releasable task already running, ignoring start");
            return;
        }
        releasableRunning.set(true);
        log.info("[memory-load] starting releasable scheduler with periodSeconds={} chunkBytes={}",
                PERIOD_SECONDS, CHUNK_SIZE_BYTES);
        releasableTask = scheduler.scheduleAtFixedRate(() -> {
            log.info("[memory-load] releasable tick started");
            byte[] chunk = new byte[CHUNK_SIZE_BYTES];
            synchronized (releasableList) {
                releasableList.add(chunk);
                if (releasableList.size() > 10) {
                    releasableList.clear();
                }
            }
            logAllocated("B_RELEASABLE");
        }, 0, PERIOD_SECONDS, TimeUnit.SECONDS);
    }

    private void logAllocated(String mode) {
        long total = totalAllocatedBytes.addAndGet(CHUNK_SIZE_BYTES);
        double gb = total / (1024.0 * 1024.0 * 1024.0);
        String msg = String.format("[memory-load] mode=%s chunkBytes=%d totalAllocatedBytes=%d (~%.3f GB)", mode, CHUNK_SIZE_BYTES, total, gb);
        log.info(msg);
        System.out.println(msg); // optional extra, goes to the same docker logs
    }

    private void stopLeaky(boolean clear) {
        if (leakyTask != null) {
            leakyTask.cancel(false);
            leakyTask = null;
        }
        leakyRunning.set(false);
        if (clear) {
            leakyList.clear();
        }
    }

    private void stopReleasable(boolean clear) {
        if (releasableTask != null) {
            releasableTask.cancel(false);
            releasableTask = null;
        }
        releasableRunning.set(false);
        if (clear) {
            synchronized (releasableList) {
                releasableList.clear();
            }
        }
    }

    public boolean isLeakyRunning() {
        return leakyRunning.get();
    }

    public boolean isReleasableRunning() {
        return releasableRunning.get();
    }

    public long getLeakyChunks() {
        return leakyList.size();
    }

    public long getReleasableChunks() {
        synchronized (releasableList) {
            return releasableList.size();
        }
    }
}
