# VPN session lifecycle — stage 3, first integration slice

The production VPN uses the same packaged Xray, TUN addresses/routes, DNS rules, socket connector and existing JNI ABI. No dynamic core activation or new root requirement. The stage addresses a concrete race: previous DNS/config preparation could delete the active socket and overwrite config.json after a STOP or another START. Preparation now resolves and builds independently, and only the active generation can publish its configuration. The same lock gates initial TUN/process publication, restart retirement and failure status; old worker threads are interrupted, with stale monitor output and cleanup guarded by generation. No new background probe is introduced.

Regression tests exercise delayed config publication, stale monitor output and worker cancellation. Existing route/failover tests remain. Physical tests: START/STOP during DNS, manual and auto switch, Wi-Fi to mobile, always-on and kill switch, revoke, game and speed monitors; compare against the author-signed prior version. Neither unit tests nor emulator startup prove real traffic isolation.

Remaining stage 3 work: eliminate remaining independent state flags and command races, process ownership across JNI (including PID reuse/reaping), Rust JNI build and ARM64 acceptance, dynamic Xray Core Manager fallback. Do not activate staged core or replace the existing signed runtime binary until device tests verify TUN descriptor inheritance, child cleanup and rollback. Rust is not implemented by this patch.

## Native runtime follow-up

The production wrapper now uses opaque non-recycled handles and serializes raw child observation, termination and reaping. The checked-in C JNI ABI stays intact. A separate Rust process runtime and minimal C JNI adapter can be cross-compiled for ARM64 API 26; they are not selected by the VPN service. See [RUST-RUNTIME.md](RUST-RUNTIME.md).
