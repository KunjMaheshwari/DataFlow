use std::fs::{self, File, OpenOptions};
use std::io::Write;
use std::path::{Path, PathBuf};

/// Advisory single-instance OS file lock stored in DAYFLOW_DATA_DIR/dayflow.lock.
/// Prevents multiple desktop/backend instances from contending over the SQLite database.
pub struct SingleInstanceLock {
    _file: File,
    path: PathBuf,
}

impl SingleInstanceLock {
    pub fn acquire(data_dir: &Path) -> Result<Self, String> {
        fs::create_dir_all(data_dir)
            .map_err(|e| format!("Failed to create data directory {}: {}", data_dir.display(), e))?;

        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = fs::set_permissions(data_dir, fs::Permissions::from_mode(0o700));
        }

        let lock_path = data_dir.join("dayflow.lock");
        let mut file = OpenOptions::new()
            .create(true)
            .read(true)
            .write(true)
            .open(&lock_path)
            .map_err(|e| format!("Failed to open lock file {}: {}", lock_path.display(), e))?;

        file.try_lock().map_err(|_| {
            format!(
                "Another instance of Kunj’s Productivity App is already running (lock held at {}).",
                lock_path.display()
            )
        })?;

        let _ = file.set_len(0);
        let _ = writeln!(file, "{}", std::process::id());
        let _ = file.flush();

        Ok(Self {
            _file: file,
            path: lock_path,
        })
    }

    pub fn path(&self) -> &Path {
        &self.path
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn should_reject_second_instance_lock_and_allow_after_release() {
        let dir = std::env::temp_dir().join(format!("dayflow-lock-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&dir);

        let first = SingleInstanceLock::acquire(&dir).expect("first lock should succeed");
        assert!(first.path().exists());

        let second = SingleInstanceLock::acquire(&dir);
        assert!(second.is_err(), "second lock must fail while first is held");

        drop(first);

        let third = SingleInstanceLock::acquire(&dir);
        assert!(third.is_ok(), "lock must succeed after first instance releases");

        let _ = fs::remove_dir_all(&dir);
    }
}
