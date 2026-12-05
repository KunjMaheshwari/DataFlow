//! DayFlow Zero Tauri 2 native host (Phase 0 Foundation Shell).
//!
//! Phase 1 will implement the supervised Java 21 backend lifecycle manager,
//! ephemeral port handshake, per-launch 256-bit token injection, and OS integrations.

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    tauri::Builder::default()
        .run(tauri::generate_context!())
        .expect("error while running DayFlow Zero desktop shell");
}
