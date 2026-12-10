# Repository conventions

- Keep client and dedicated-server mod manifests separate. Pin Minecraft 1.21.1 and NeoForge 21.1.264 unless a release explicitly migrates both.
- Verify SHA-1 against the actual upstream JAR when updating a mod entry.
- Document gameplay, world generation, visual presets and server-only changes in the relevant changelog section.
- Keep account files, live server settings, player data, worlds, runtime logs and third-party binaries outside version control.
