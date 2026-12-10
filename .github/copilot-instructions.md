# Repository conventions

- Hydromechanics is based on The Modern Colony 3.0.1. Preserve the upstream project and exact version links in README.md. The upstream project page is https://www.curseforge.com/minecraft/modpacks/the-modern-colony and the pinned file page is https://www.curseforge.com/minecraft/modpacks/the-modern-colony/files/9656920.
- Use `main` for the integrated project, `client` for client configuration, and `server` for dedicated-server configuration. Treat `upstream/3.0.1` as the original manifest snapshot.
- Keep client and dedicated-server mod manifests separate. Pin Minecraft 1.21.1 and NeoForge 21.1.264 unless a release explicitly migrates both.
- Verify SHA-1 against the actual upstream JAR when updating a mod entry.
- Use `Build-Pack.ps1` with an installed base profile and a new destination. Report pack assembly and actual game startup as separate checks.
- Document gameplay, world generation, visual presets and server-only changes in the relevant changelog section.
- Keep account files, live server settings, player data, worlds, runtime logs and third-party binaries outside version control.
