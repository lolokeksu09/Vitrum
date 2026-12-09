//! Rust child-process runtime used by Release and the explicitly opted-in Clone.
//! No external crates; Android and Linux only.
use std::{
    collections::HashMap,
    ffi::{c_char, c_int, CStr, OsStr},
    fs::OpenOptions,
    io,
    os::unix::{ffi::OsStrExt, fs::OpenOptionsExt, process::CommandExt},
    process::{Child, Command, Stdio},
    sync::{Arc, Mutex, OnceLock},
    thread,
    time::{Duration, Instant},
};

extern "C" {
    fn fcntl(fd: c_int, cmd: c_int, ...) -> c_int;
    fn kill(pid: c_int, sig: c_int) -> c_int;
}
const F_GETFD: c_int = 1;
const F_SETFD: c_int = 2;
const FD_CLOEXEC: c_int = 1;
const SIGTERM: c_int = 15;

struct Registry {
    next: i32,
    children: HashMap<i32, Child>,
    retired: Vec<Child>,
    reaper_scheduled: bool,
}
impl Registry {
    fn new() -> Self {
        Self { next: 1, children: HashMap::new(), retired: Vec::new(), reaper_scheduled: false }
    }
    fn start(&mut self, command: &mut Command) -> io::Result<i32> {
        if self.next == i32::MAX {
            return Err(io::Error::other("process handle space exhausted"));
        }
        self.reap_retired();
        self.reap_exited();
        if !self.retired.is_empty() {
            return Err(io::Error::other("previous child has not exited"));
        }
        let child = command.spawn()?;
        let handle = self.next;
        self.next += 1;
        self.children.insert(handle, child);
        Ok(handle)
    }
    fn running(&mut self, handle: i32) -> bool {
        // Polling an active process also collects exited retired children.
        self.reap_retired();
        match self.children.get_mut(&handle).map(Child::try_wait) {
            Some(Ok(None)) => true,
            Some(Ok(Some(_))) => { self.children.remove(&handle); false }
            // Do not signal a child whose wait status could not be established.
            Some(Err(_)) => false,
            None => false,
        }
    }
    // Callers normally poll or stop their handles. A short-lived child may
    // finish before either happens. Collect only confirmed exits on the next
    // spawn; retain ownership on uncertain wait status and preserve live peers.
    fn reap_exited(&mut self) {
        self.children.retain(|_, child| !matches!(child.try_wait(), Ok(Some(_))));
    }
    fn reap_retired(&mut self) {
        self.retired.retain_mut(|child| !matches!(child.try_wait(), Ok(Some(_))));
    }
    fn take(&mut self, handle: i32) -> Option<Child> {
        self.children.remove(&handle)
    }
    fn stop(&mut self, handle: i32) {
        self.reap_retired();
        if let Some(child) = self.take(handle) {
            if let Some(pending) = stop_child(child) { self.retired.push(pending); }
        }
    }
}
type SharedRegistry = Arc<Mutex<Registry>>;
static REGISTRY: OnceLock<SharedRegistry> = OnceLock::new();
fn registry() -> &'static SharedRegistry {
    REGISTRY.get_or_init(|| Arc::new(Mutex::new(Registry::new())))
}

// One bounded worker per registry, not one thread per child. Keep ownership
// after the budget expires, so replacement is still rejected until reaped.
// Schedule again on subsequent JNI activity if necessary.
fn schedule_retired_reap(shared: &SharedRegistry, r: &mut Registry) {
    if r.retired.is_empty() || r.reaper_scheduled {
        return;
    }
    r.reaper_scheduled = true;
    let shared = Arc::clone(shared);
    if thread::Builder::new().name("vitrum-retired-reaper".into()).spawn(move || {
        for attempt in 0..40 {
            thread::sleep(Duration::from_millis(50));
            let Ok(mut r) = shared.lock() else { return; };
            r.reap_retired();
            if r.retired.is_empty() || attempt == 39 {
                r.reaper_scheduled = false;
                return;
            }
        }
    }).is_err() {
        // Thread creation failure must not discard the child or block future
        // scheduling attempts. Existing opportunistic reaping remains active.
        r.reaper_scheduled = false;
    }
}

fn inherit_fd(command: &mut Command, fd: c_int) {
    if fd < 0 {
        command.env_remove("XRAY_TUN_FD").env_remove("xray.tun.fd");
        return;
    }
    command.env("XRAY_TUN_FD", fd.to_string()).env("xray.tun.fd", fd.to_string());
    // Only fcntl and errno access occur after fork, not allocation, environment
    // mutation or a lock. Parent descriptor flags are left unchanged.
    unsafe {
        command.pre_exec(move || {
            let flags = fcntl(fd, F_GETFD);
            if flags < 0 || fcntl(fd, F_SETFD, flags & !FD_CLOEXEC) < 0 {
                return Err(io::Error::last_os_error());
            }
            Ok(())
        });
    }
}
// Retain ownership on uncertain wait/kill outcomes. Never launch a replacement
// while an earlier child that was asked to stop can still own the TUN.
fn stop_child(mut child: Child) -> Option<Child> {
    match child.try_wait() {
        Ok(Some(_)) => return None,
        Err(_) => return Some(child),
        Ok(None) => {}
    }
    unsafe { kill(child.id() as c_int, SIGTERM); }
    let deadline = Instant::now() + Duration::from_millis(300);
    while Instant::now() < deadline {
        match child.try_wait() {
            Ok(Some(_)) => return None,
            Err(_) => return Some(child),
            Ok(None) => thread::sleep(Duration::from_millis(20)),
        }
    }
    match child.try_wait() {
        Ok(Some(_)) => return None,
        Err(_) => return Some(child),
        Ok(None) => {}
    }
    let _ = child.kill();
    let deadline = Instant::now() + Duration::from_millis(500);
    while Instant::now() < deadline {
        match child.try_wait() {
            Ok(Some(_)) => return None,
            Err(_) => return Some(child),
            Ok(None) => thread::sleep(Duration::from_millis(20)),
        }
    }
    Some(child)
}

unsafe fn path<'a>(ptr: *const c_char) -> Option<&'a OsStr> {
    if ptr.is_null() { None } else { Some(OsStr::from_bytes(CStr::from_ptr(ptr).to_bytes())) }
}

/// C ABI for the separate JNI adapter. Inputs must be valid NUL-terminated strings.
#[no_mangle]
pub unsafe extern "C" fn vitrum_spawn(
    exe: *const c_char, cfg: *const c_char, assets: *const c_char,
    log: *const c_char, fd: c_int,
) -> c_int {
    let (Some(exe), Some(cfg), Some(assets), Some(log)) =
        (path(exe), path(cfg), path(assets), path(log)) else { return -1; };
    let result = (|| -> io::Result<i32> {
        let output = OpenOptions::new().create(true).append(true).mode(0o600).open(log)?;
        let stderr = output.try_clone()?;
        let mut command = Command::new(exe);
        command.arg("run").arg("-c").arg(cfg)
            .env("XRAY_LOCATION_ASSET", assets)
            .env("xray.location.asset", assets)
            .stdin(Stdio::null()).stdout(Stdio::from(output)).stderr(Stdio::from(stderr));
        inherit_fd(&mut command, fd);
        let shared = registry();
        let mut r = shared.lock().map_err(|_| io::Error::other("registry unavailable"))?;
        let result = r.start(&mut command);
        schedule_retired_reap(shared, &mut r);
        result
    })();
    result.unwrap_or(-1)
}

#[no_mangle]
pub extern "C" fn vitrum_alive(handle: c_int) -> c_int {
    let shared = registry();
    shared.lock().map(|mut r| {
        let running = r.running(handle);
        schedule_retired_reap(shared, &mut r);
        i32::from(running)
    }).unwrap_or(0)
}

#[no_mangle]
pub extern "C" fn vitrum_stop(handle: c_int) {
    let shared = registry();
    if let Ok(mut r) = shared.lock() {
        r.stop(handle);
        schedule_retired_reap(shared, &mut r);
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::{fs::File, os::fd::AsRawFd};

    #[test]
    fn obsolete_handle_does_not_stop_replacement() {
        let mut r = Registry::new();
        let first = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        r.stop(first);
        let next = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        assert_ne!(first, next);
        assert!(r.take(first).is_none());
        assert!(r.running(next));
        r.stop(next);
    }

    #[test]
    fn retired_child_blocks_spawn_until_exit() {
        let mut r = Registry::new();
        let child = Command::new("sleep").arg("30").spawn().unwrap();
        r.retired.push(child);
        assert!(r.start(&mut Command::new("true")).is_err());
        let child = r.retired.first_mut().unwrap();
        child.kill().unwrap();
        child.wait().unwrap();
        r.reap_retired();
        assert!(r.retired.is_empty());
        let handle = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        r.stop(handle);
        assert!(!r.running(handle));
    }

    #[test]
    fn term_resistant_child_is_reaped_before_replacement() {
        use std::io::{BufRead, BufReader};
        let mut r = Registry::new();
        let mut command = Command::new("sh");
        command.args(["-c", "trap '' TERM; echo ready; exec sleep 30"]).stdout(Stdio::piped());
        let handle = r.start(&mut command).unwrap();
        let mut ready = String::new();
        BufReader::new(r.children.get_mut(&handle).unwrap().stdout.take().unwrap())
            .read_line(&mut ready).unwrap();
        assert_eq!(ready.trim(), "ready");
        r.stop(handle);
        assert!(r.retired.is_empty());
        assert!(!r.running(handle));
    }

    #[test]
    fn failed_exec_has_no_registered_child() {
        let mut r = Registry::new();
        assert!(r.start(&mut Command::new("/no-such-vitrum-executable")).is_err());
        assert!(r.children.is_empty());
    }

    #[test]
    fn polling_collects_exited_retired_child_without_replacement() {
        let mut r = Registry::new();
        let current = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        let mut retired = Command::new("sleep").arg("30").spawn().unwrap();
        retired.kill().unwrap();
        retired.wait().unwrap();
        r.retired.push(retired);
        assert!(r.running(current));
        assert!(r.retired.is_empty());
        r.stop(current);
    }

    #[test]
    fn background_reaper_collects_without_another_native_call() {
        let shared = Arc::new(Mutex::new(Registry::new()));
        {
            let mut r = shared.lock().unwrap();
            let child = Command::new("sleep").arg("30").spawn().unwrap();
            r.retired.push(child);
            schedule_retired_reap(&shared, &mut r);
            assert!(r.reaper_scheduled);
            schedule_retired_reap(&shared, &mut r);
            r.retired[0].kill().unwrap();
        }
        let deadline = Instant::now() + Duration::from_secs(5);
        loop {
            {
                // Inspect only: do not call running/start/stop/reap_retired.
                let r = shared.lock().unwrap();
                if r.retired.is_empty() {
                    assert!(!r.reaper_scheduled);
                    break;
                }
            }
            assert!(Instant::now() < deadline, "retired child was not collected");
            thread::sleep(Duration::from_millis(20));
        }
    }

    #[test]
    fn empty_registry_does_not_schedule_reaper() {
        let shared = Arc::new(Mutex::new(Registry::new()));
        let mut r = shared.lock().unwrap();
        schedule_retired_reap(&shared, &mut r);
        assert!(!r.reaper_scheduled);
    }

    #[test]
    fn concurrent_handles_remain_independent() {
        let mut r = Registry::new();
        let a = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        let b = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        assert_ne!(a, b);
        r.stop(a);
        assert!(!r.running(a));
        assert!(r.running(b));
        r.stop(a);
        assert!(r.running(b));
        r.stop(b);
    }

    #[test]
    fn next_spawn_collects_unpolled_exit_and_preserves_live_peer() {
        let mut r = Registry::new();
        let live = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        let ended = r.start(&mut Command::new("true")).unwrap();
        // Wait using the owned Child, without calling the public polling path.
        assert!(r.children.get_mut(&ended).unwrap().wait().unwrap().success());
        let next = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        assert!(!r.children.contains_key(&ended));
        assert_ne!(ended, next);
        assert!(r.running(live));
        r.stop(ended);
        assert!(r.running(next));
        r.stop(live);
        r.stop(next);
    }

    #[test]
    fn failed_spawn_also_collects_confirmed_exits() {
        let mut r = Registry::new();
        let ended = r.start(&mut Command::new("true")).unwrap();
        assert!(r.children.get_mut(&ended).unwrap().wait().unwrap().success());
        assert!(r.start(&mut Command::new("/no-such-vitrum-executable")).is_err());
        assert!(r.children.is_empty());
    }

    #[test]
    fn repeated_failed_exec_and_stop_preserve_live_peer() {
        let mut r = Registry::new();
        let peer = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        let mut previous = peer;
        for _ in 0..8 {
            assert!(r.start(&mut Command::new("/no-such-vitrum-executable")).is_err());
            let mut invalid = Command::new("true");
            inherit_fd(&mut invalid, i32::MAX);
            assert!(r.start(&mut invalid).is_err());
            let current = r.start(&mut Command::new("sleep").arg("30")).unwrap();
            assert!(current > previous);
            if previous != peer { r.stop(previous); }
            assert!(r.running(peer));
            assert!(r.running(current));
            r.stop(current);
            assert!(!r.running(current));
            previous = current;
        }
        assert_eq!(r.children.len(), 1);
        assert!(r.running(peer));
        r.stop(peer);
        assert!(r.retired.is_empty());
        assert!(r.children.is_empty());
    }

    #[test]
    fn natural_exit_retires_handle_without_reusing_it() {
        let mut r = Registry::new();
        let a = r.start(&mut Command::new("true")).unwrap();
        let deadline = Instant::now() + Duration::from_secs(5);
        while r.running(a) {
            assert!(Instant::now() < deadline);
            thread::sleep(Duration::from_millis(10));
        }
        assert!(!r.children.contains_key(&a));
        let b = r.start(&mut Command::new("sleep").arg("30")).unwrap();
        assert_ne!(a, b);
        r.stop(a);
        assert!(r.running(b));
        r.stop(b);
    }

    #[test]
    fn probe_without_tun_removes_both_inherited_environment_names() {
        let mut command = Command::new("env");
        command.env("XRAY_TUN_FD", "42").env("xray.tun.fd", "42");
        inherit_fd(&mut command, -1);
        let output = command.output().unwrap();
        assert!(output.status.success());
        let env = String::from_utf8_lossy(&output.stdout);
        assert!(!env.lines().any(|line| line.starts_with("XRAY_TUN_FD=") ||
            line.starts_with("xray.tun.fd=")));
    }

    #[test]
    fn closed_descriptor_rejects_spawn() {
        let mut command = Command::new("true");
        inherit_fd(&mut command, i32::MAX);
        assert!(command.spawn().is_err());
    }

    #[test]
    fn tun_descriptor_survives_exec_without_mutating_parent_flags() {
        let file = File::open("/dev/null").unwrap();
        let fd = file.as_raw_fd();
        let before = unsafe { fcntl(fd, F_GETFD) };
        let mut command = Command::new("sh");
        command.args(["-c", "test -e /proc/self/fd/$XRAY_TUN_FD"]);
        inherit_fd(&mut command, fd);
        assert!(command.status().unwrap().success());
        assert_eq!(before, unsafe { fcntl(fd, F_GETFD) });
    }
}
