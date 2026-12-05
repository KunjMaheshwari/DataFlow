package com.dayflow.zero.system;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Detects abrupt parent-process death so the Java backend never lingers as an orphan
 * holding the SQLite lock:
 * 1. Watches stdin for EOF (the Tauri supervisor keeps stdin open for the full lifetime).
 * 2. Optionally monitors --dayflow.lifecycle.parent-pid liveness via ProcessHandle.
 */
@Component
public class ParentProcessWatchdog {

    private static final Logger log = LoggerFactory.getLogger(ParentProcessWatchdog.class);

    private final ShutdownService shutdownService;
    private final boolean watchStdinEof;
    private final long parentPid;

    public ParentProcessWatchdog(
            ShutdownService shutdownService,
            @Value("${dayflow.lifecycle.watch-stdin-eof:true}") boolean watchStdinEof,
            @Value("${dayflow.lifecycle.parent-pid:-1}") long parentPid) {
        this.shutdownService = shutdownService;
        this.watchStdinEof = watchStdinEof;
        this.parentPid = parentPid;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startWatching() {
        if (watchStdinEof) {
            startStdinWatcher(System.in, () -> shutdownService.initiateGracefulShutdown("parent-stdin-eof"));
        }
        if (parentPid > 0) {
            startParentPidWatcher(parentPid, () -> shutdownService.initiateGracefulShutdown("parent-pid-exited"));
        }
    }

    static Thread startStdinWatcher(InputStream inputStream, Runnable onParentGone) {
        Thread thread = new Thread(() -> {
            try {
                while (inputStream.read() != -1) {
                    // Drain any unexpected bytes while parent remains alive
                }
                log.info("Detected stdin EOF — parent process exited");
                onParentGone.run();
            } catch (IOException e) {
                log.info("Detected stdin stream closure ({}) — parent process exited", e.getMessage());
                onParentGone.run();
            }
        }, "dayflow-stdin-watchdog");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    static Thread startParentPidWatcher(long pid, Runnable onParentGone) {
        Thread thread = new Thread(() -> {
            Optional<ProcessHandle> handle = ProcessHandle.of(pid);
            if (handle.isEmpty() || !handle.get().isAlive()) {
                log.info("Parent PID {} is no longer alive", pid);
                onParentGone.run();
                return;
            }
            handle.get().onExit().thenRun(() -> {
                log.info("Parent PID {} exited", pid);
                onParentGone.run();
            });
        }, "dayflow-parent-pid-watchdog");
        thread.setDaemon(true);
        thread.start();
        return thread;
    }
}
