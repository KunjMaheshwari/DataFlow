package com.dayflow.zero.system;

import com.dayflow.zero.system.repository.SystemSettingsRepository;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Service;

/**
 * Coordinates idempotent graceful shutdown: checkpoints SQLite WAL and closes
 * the Spring application context cleanly.
 */
@Service
public class ShutdownService {

    private static final Logger log = LoggerFactory.getLogger(ShutdownService.class);

    private final ConfigurableApplicationContext context;
    private final SystemSettingsRepository repository;
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    public ShutdownService(
            ConfigurableApplicationContext context,
            SystemSettingsRepository repository) {
        this.context = context;
        this.repository = repository;
    }

    public void initiateGracefulShutdown(String reason) {
        initiateGracefulShutdown(reason, true);
    }

    public void initiateGracefulShutdown(String reason, boolean async) {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        log.info("Initiating graceful backend shutdown (reason={})", reason);

        Runnable shutdownTask = () -> {
            try {
                // Brief pause when async so HTTP 202 response flushes cleanly to caller
                if (async) {
                    Thread.sleep(100);
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            try {
                repository.checkpointWal();
                log.info("SQLite WAL checkpoint completed");
            } catch (Exception e) {
                log.warn("Best-effort WAL checkpoint failed during shutdown: {}", e.getMessage());
            }
            try {
                context.close();
            } catch (Exception e) {
                log.warn("Error closing Spring context: {}", e.getMessage());
            }
        };

        if (async) {
            Thread thread = new Thread(shutdownTask, "dayflow-graceful-shutdown");
            thread.setDaemon(false);
            thread.start();
        } else {
            shutdownTask.run();
        }
    }

    public boolean isShuttingDown() {
        return shuttingDown.get();
    }
}
