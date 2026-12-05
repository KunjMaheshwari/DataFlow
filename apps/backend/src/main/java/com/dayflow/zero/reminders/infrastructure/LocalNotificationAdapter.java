package com.dayflow.zero.reminders.infrastructure;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Default local notification adapter.
 *
 * <p>Records delivery safely for the in-app notification center and coordinates
 * native desktop delivery with the Tauri shell (which reports OS availability
 * and permission state via /api/v1/reminders/diagnostics/permission).
 * Never crashes or blocks when OS notification permission is denied.
 */
@Component
public class LocalNotificationAdapter implements NotificationAdapter {

    private static final Set<String> VALID_PERMISSIONS = Set.of("granted", "denied", "default", "unsupported");

    private final AtomicBoolean nativeAvailable = new AtomicBoolean(detectOsNativeSupport());
    private final AtomicReference<String> permissionState = new AtomicReference<>("default");

    @Override
    public DeliveryOutcome deliver(DeliveryPayload payload) {
        // Native desktop notifications are dispatched by the Tauri shell from pending
        // notifications when permission is granted; when denied, in-app delivery still succeeds.
        return DeliveryOutcome.success(false);
    }

    @Override
    public String adapterName() {
        String os = System.getProperty("os.name", "unknown").toLowerCase(Locale.ROOT);
        if (os.contains("mac")) return "tauri-macos-local";
        if (os.contains("win")) return "tauri-windows-local";
        return "tauri-linux-local";
    }

    @Override
    public boolean isNativeAvailable() {
        return nativeAvailable.get();
    }

    @Override
    public String permissionState() {
        return permissionState.get();
    }

    @Override
    public void updateNativeState(boolean available, String permission) {
        nativeAvailable.set(available);
        if (permission != null && VALID_PERMISSIONS.contains(permission.trim().toLowerCase(Locale.ROOT))) {
            permissionState.set(permission.trim().toLowerCase(Locale.ROOT));
        }
    }

    private static boolean detectOsNativeSupport() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return os.contains("mac") || os.contains("win") || os.contains("linux");
    }
}
