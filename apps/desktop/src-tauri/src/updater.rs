use serde::Serialize;

/// Runtime status of the Tauri 2 updater configuration.
/// Ensures the application never bypasses cryptographic signature verification
/// and clearly reports an unavailable state when signing keys or HTTPS endpoints
/// have not yet been configured for distribution.
#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub struct UpdaterConfigStatus {
    pub configured: bool,
    pub current_version: String,
    pub endpoint: Option<String>,
    pub reason: Option<String>,
}

/// Validates updater plugin configuration (HTTPS endpoints + non-empty public key).
pub fn evaluate_updater_config(
    current_version: &str,
    endpoints: &[String],
    pubkey: &str,
) -> UpdaterConfigStatus {
    let trimmed_key = pubkey.trim();
    let first_endpoint = endpoints.first().map(|e| e.trim().to_string());

    if endpoints.is_empty() || first_endpoint.as_deref().unwrap_or("").is_empty() {
        return UpdaterConfigStatus {
            configured: false,
            current_version: current_version.to_string(),
            endpoint: None,
            reason: Some(
                "No HTTPS update endpoint is configured yet. Automatic updates are unavailable in this local build."
                    .to_string(),
            ),
        };
    }

    if !endpoints.iter().all(|e| e.trim().starts_with("https://")) {
        return UpdaterConfigStatus {
            configured: false,
            current_version: current_version.to_string(),
            endpoint: first_endpoint,
            reason: Some(
                "Update endpoints must use HTTPS. Automatic updates are disabled for security."
                    .to_string(),
            ),
        };
    }

    if trimmed_key.is_empty() || trimmed_key.contains("REPLACE_WITH") {
        return UpdaterConfigStatus {
            configured: false,
            current_version: current_version.to_string(),
            endpoint: first_endpoint,
            reason: Some(
                "Updater signing public key is not configured yet. Configure plugins.updater.pubkey and publish signed GitHub Releases to enable automatic updates."
                    .to_string(),
            ),
        };
    }

    UpdaterConfigStatus {
        configured: true,
        current_version: current_version.to_string(),
        endpoint: first_endpoint,
        reason: None,
    }
}

/// Reads the updater plugin config from the compiled Tauri configuration.
pub fn inspect_app_updater_config(app: &tauri::AppHandle) -> UpdaterConfigStatus {
    let version = app.package_info().version.to_string();
    let raw = app.config().plugins.0.get("updater");
    let mut endpoints: Vec<String> = Vec::new();
    let mut pubkey = String::new();

    if let Some(cfg) = raw {
        if let Some(arr) = cfg.get("endpoints").and_then(|v| v.as_array()) {
            for item in arr {
                if let Some(s) = item.as_str() {
                    endpoints.push(s.to_string());
                }
            }
        }
        if let Some(k) = cfg.get("pubkey").and_then(|v| v.as_str()) {
            pubkey = k.to_string();
        }
    }

    evaluate_updater_config(&version, &endpoints, &pubkey)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn should_mark_unconfigured_when_pubkey_missing() {
        let status = evaluate_updater_config(
            "1.0.0",
            &["https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json"
                .to_string()],
            "",
        );
        assert!(!status.configured);
        assert!(status.reason.unwrap().contains("public key"));
    }

    #[test]
    fn should_reject_non_https_endpoints() {
        let status = evaluate_updater_config(
            "1.0.0",
            &["http://example.com/latest.json".to_string()],
            "dW50cnVzdGVkIGNvbW1lbnQ6IG1pbmlzaWduIHB1YmxpYyBrZXk=",
        );
        assert!(!status.configured);
        assert!(status.reason.unwrap().contains("HTTPS"));
    }

    #[test]
    fn should_accept_https_endpoint_with_pubkey() {
        let status = evaluate_updater_config(
            "1.0.0",
            &["https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json"
                .to_string()],
            "dW50cnVzdGVkIGNvbW1lbnQ6IG1pbmlzaWduIHB1YmxpYyBrZXk=",
        );
        assert!(status.configured);
        assert!(status.reason.is_none());
        assert_eq!(status.current_version, "1.0.0");
    }
}
