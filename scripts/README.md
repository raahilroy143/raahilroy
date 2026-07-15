# NativTerm shell scripts

Portable, **real** POSIX/bash scripts that run natively on Linux, Android
(Termux or the NativTerm bootstrap shell), macOS, iOS and Windows (WSL /
MSYS2 / Cygwin / Git Bash). They detect the host automatically — see
`lib/platform.sh`.

## Quick start

```bash
cd scripts
bash lib/platform.sh --print   # what was detected?
bash sys-info.sh                # CPU / mem / kernel / network
bash net.sh all                 # interfaces, sockets, public IP
bash dev.sh detect              # which compilers are present
bash bootstrap.sh --with-tools # link scripts + optionally install CLI tools
source ~/.nativterm/profile     # activate the environment
```

Install the helpers onto `PATH`:

```bash
bash install.sh            # -> ~/.local/bin (or ~/bin)
sudo bash install.sh --system   # -> /usr/local/bin
```

## Files

| File              | Description                                              |
|-------------------|----------------------------------------------------------|
| `lib/platform.sh` | Detects `PLATFORM_OS`, `PLATFORM_ARCH`, `PLATFORM_ABI`, `PLATFORM_LIBC`, `PLATFORM_PKG`, `PLATFORM_BITS`. Sourced by every script. |
| `lib/common.sh`  | `log`/`ok`/`warn`/`err`/`die`, `require_root`, `confirm`, `ensure_dir`. |
| `sys-info.sh`     | System + architecture summary.                            |
| `net.sh`          | `ifaces` `stat` `pubip` `dns <host>` `probe <h> <p>` `all`. |
| `pkg.sh`          | `update`/`install`/`remove`/`search` via the native pkg mgr. |
| `dev.sh`          | `detect` toolchains, `install` base toolchain, `test` a C build. |
| `bootstrap.sh`    | Link scripts, write `~/.nativterm/profile`, optional tools. |
| `install.sh`      | Symlink helpers into `PATH`.                             |

## Why not "run Windows/Mac/iOS binaries on Android"?

A terminal app on Android can only `exec` **Linux ELF** binaries (ARM or x86)
— the same constraint Termux has. The cross-platform value here is the
**shell scripts**: they are plain POSIX/bash and execute unchanged on every
platform listed above, dispatching to the correct native package manager,
toolchain and system calls per host.
