mod http_client;
mod lock;
mod notifications;
mod supervisor;
mod updater;

use lock::SingleInstanceLock;
use notifications::{
    DesktopNotificationManager, NativeNotificationResult, NativeNotificationStatus,
};
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use supervisor::{
    resolve_backend_jar, resolve_java_bin, BackendConnectionInfo, BackendSupervisor,
};
use tauri::{Emitter, Manager, RunEvent};
use updater::{inspect_app_updater_config, UpdaterConfigStatus};

struct AppRuntimeState {
    supervisor: Arc<BackendSupervisor>,
    notifications: DesktopNotificationManager,
    _instance_lock: Mutex<Option<SingleInstanceLock>>,
}

#[tauri::command]
fn get_backend_connection(state: tauri::State<'_, AppRuntimeState>) -> BackendConnectionInfo {
    state.supervisor.connection_info()
}

#[tauri::command]
fn restart_backend(state: tauri::State<'_, AppRuntimeState>) -> Result<BackendConnectionInfo, String> {
    state.supervisor.restart()
}

#[tauri::command]
fn get_notification_status(state: tauri::State<'_, AppRuntimeState>) -> NativeNotificationStatus {
    state.notifications.status()
}

#[tauri::command]
fn set_notification_permission(
    state: tauri::State<'_, AppRuntimeState>,
    permission: String,
) -> NativeNotificationStatus {
    state.notifications.set_permission(&permission)
}

#[tauri::command]
fn send_native_notification(
    state: tauri::State<'_, AppRuntimeState>,
    title: String,
    body: String,
    sound: bool,
) -> NativeNotificationResult {
    state.notifications.send(&title, &body, sound)
}

#[tauri::command]
fn get_updater_config_status(app: tauri::AppHandle) -> UpdaterConfigStatus {
    inspect_app_updater_config(&app)
}

#[tauri::command]
fn restart_for_update(app: tauri::AppHandle, state: tauri::State<'_, AppRuntimeState>) {
    // Gracefully checkpoint SQLite and terminate the bundled Java backend before relaunching
    state.supervisor.shutdown();
    app.restart();
}

fn resolve_data_dir(app: &tauri::App) -> PathBuf {
    if let Ok(explicit) = std::env::var("DAYFLOW_DATA_DIR") {
        if !explicit.trim().is_empty() {
            return PathBuf::from(explicit);
        }
    }
    app.path()
        .app_data_dir()
        .unwrap_or_else(|_| PathBuf::from(".dayflow-zero"))
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_process::init())
        .setup(|app| {
            let updater_status = inspect_app_updater_config(app.handle());
            if updater_status.configured {
                app.handle()
                    .plugin(tauri_plugin_updater::Builder::new().build())?;
            }

            let data_dir = resolve_data_dir(app);
            let instance_lock = SingleInstanceLock::acquire(&data_dir).map_err(|e| {
                eprintln!("[dayflow] {}", e);
                std::io::Error::new(std::io::ErrorKind::AlreadyExists, e)
            })?;

            let resource_dir = app.path().resource_dir().ok();
            let java_bin = resolve_java_bin(resource_dir.as_deref());
            let backend_jar = resolve_backend_jar(resource_dir.as_deref());
            let allow_dev_origins = cfg!(debug_assertions);

            let supervisor = Arc::new(BackendSupervisor::new(
                data_dir,
                java_bin,
                backend_jar,
                allow_dev_origins,
            ));

            let app_handle = app.handle().clone();
            supervisor.set_emitter(Arc::new(move |event, payload| {
                let _ = app_handle.emit(event, payload);
            }));

            app.manage(AppRuntimeState {
                supervisor: Arc::clone(&supervisor),
                notifications: DesktopNotificationManager::new(),
                _instance_lock: Mutex::new(Some(instance_lock)),
            });

            // Boot backend asynchronously so the desktop window renders immediately
            let boot_supervisor = Arc::clone(&supervisor);
            std::thread::spawn(move || {
                match boot_supervisor.start() {
                    Ok(_) => boot_supervisor.spawn_watchdog(),
                    Err(err) => {
                        eprintln!("[dayflow] Backend startup failed: {}", err);
                    }
                }
            });

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_backend_connection,
            restart_backend,
            get_notification_status,
            set_notification_permission,
            send_native_notification,
            get_updater_config_status,
            restart_for_update
        ])
        .build(tauri::generate_context!())
        .expect("error while building Kunj’s Productivity App desktop application");

    app.run(|app_handle, event| {
        if let RunEvent::ExitRequested { .. } | RunEvent::Exit = event {
            if let Some(state) = app_handle.try_state::<AppRuntimeState>() {
                state.supervisor.shutdown();
            }
        }
    });
}
