This directory holds the per-ABI bootstrap archives that Bootstrap.kt extracts
at first launch.

The archives are NOT checked into git (they are large binary rootfs tarballs).
Generate them with the repo-root helper:

    ./make-bootstrap.sh                 # builds from bootstrap/src/<arch>/
    BOOTSTRAP_URL_BASE=https://.../bootstrap-<ver> ./make-bootstrap.sh --fetch

Supported ABIs -> archive names:
    arm64-v8a  -> aarch64.zip
    armeabi-v7a -> arm.zip
    x86_64      -> x86_64.zip
    x86         -> i686.zip

Each zip is a minimal Linux rootfs (bin/, lib/, …) compiled for the ABI,
containing at least a shell (bash/sh), coreutils and the dynamic linker.
If no archive is present for the device ABI, the app falls back to the system
shell (/system/bin/sh) so the terminal still works.
