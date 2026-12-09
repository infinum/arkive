# serveWebShowcase — design (Productive task 2257)

## Intent

The showcase fetches `arkive-showcase.json`, so opening `index.html` from disk shows a
blank page. Today a new user has to know about Android Studio's "Open In → Browser" or
a manual `python3 -m http.server`. Arkive should ship a task that serves the generated
catalogue and prints its URL, so viewing it is as obvious as generating it.

## Goals / non-goals / anti-goals

- **Goal:** `./gradlew serveWebShowcase` on the root project serves
  `<root>/build/generated/arkive/showcase/` at a printed `http://localhost:<port>/` URL.
- **Goal:** README, the setup skill, the shared cheatsheet and the repo docs point at the
  task instead of python / the IDE trick.
- **Non-goal:** regenerating. The task serves what is already built (user's choice, option
  B). `./gradlew generateWebShowcase serveWebShowcase` does both in one line.
- **Non-goal:** opening a browser. The task only prints the URL; the setup skill opens it.
- **Non-goal:** live reload / `--continuous` integration.
- **Anti-goal:** a server that outlives the build (a daemon thread holding the port, or an
  orphaned process). **Anti-goal:** any new dependency, or relying on python being installed.

## Approaches

| Approach | Trade-off | Verdict |
|---|---|---|
| **Blocking task** — the action runs the server until Ctrl+C / Studio's stop button | Occupies the Gradle invocation; agents run it in the background | **Chosen** |
| Detached thread in the Gradle daemon | Outlives the build, holds the port, dies whenever the daemon does, can serve stale state | Rejected |
| Detached forked JVM | Needs a stop task, PID/port bookkeeping, leaves orphans | Rejected |
| Serve depends on `generateWebShowcase` (option A) | One command, but any changed preview means minutes of recording before anything opens | Rejected by user |
| Serve only what exists, `mustRunAfter(generateWebShowcase)` (option B) | Instant re-viewing; fresh view needs both task names | **Chosen by user** |

Server implementation: `com.sun.net.httpserver.HttpServer` with a small static-file
handler. The JDK's `SimpleFileServer` / `jwebserver` need JDK 18 and Arkive's floor is 17.

## Design

- **Task** `ServeWebShowcaseTask` (internal), name `serveWebShowcase`, group `arkive`.
  Registered in **both** root-task paths in `ArkivePlugin`: the eager root-application
  registration (required under configure-on-demand) and the `projectsEvaluated` fallback
  in `addRootTasks`, with the same "already registered?" guard.
- **Inputs:** the showcase dir (`@Internal DirectoryProperty`, set to the same
  `FD_GENERATED` path `generateWebShowcase` writes) and a port (`@Input` + `@Option(--port)`,
  default **8090**). No `project` access in the action, so it works under the configuration cache.
- **Ordering:** `mustRunAfter(generateWebShowcase)`, never `dependsOn`.
- **Never up-to-date / never cached:** `doNotTrackState(...)`.
- **Missing output:** if `arkive-showcase.json` is absent, fail with
  "No showcase at <path> — run `./gradlew generateWebShowcase` first (or both: `./gradlew generateWebShowcase serveWebShowcase`)."
- **Port busy:** fail with a clear message naming `--port` (my call: no silent fallback
  to another port, so the printed/scripted URL stays predictable).
- **Binding:** `127.0.0.1` only (my call: never expose the catalogue on the LAN).
- **Handler:** `/` and directories → `index.html`; content types for html, js, css, json,
  png, svg (others `application/octet-stream`); 404 for missing files; requests that
  resolve outside the showcase dir → 404 (path-traversal guard); `Cache-Control: no-store`
  so a regenerated catalogue reloads fresh.
- **Lifecycle:** start, log `Arkive showcase: http://localhost:<port>/ (Ctrl+C to stop)`
  at lifecycle level, then block until interrupted; stop the server in `finally`.

## Docs and skills

- **README** "Generate and view": `./gradlew generateWebShowcase serveWebShowcase`, with the
  re-view-only form and `--port`; keep the IDE "Open In → Browser" as the no-terminal alternative.
- **setup skill** (`.agents/skills/setup/SKILL.md`) step "Serve it": run
  `./gradlew serveWebShowcase` in the background, then open `http://localhost:8090`;
  tell the user how to stop it. **Fallback** (my call): if the task is not found (the
  installed Arkive predates it), use the old `python3 -m http.server 8090` line. The
  troubleshooting row for the blank page points at `serveWebShowcase`; add a row for
  "port 8090 in use" → `--port`.
- **Shared cheatsheet** (`.agents/skills/_shared/references/arkive-cheatsheet.md`): add
  `serveWebShowcase` to the tasks table; the "Aggregated site" row points at it.
- **Repo docs:** CLAUDE.md commands (samples pipeline line) and CLAUDE-README.md "To view".

## Verification

- Unit test (plugin) for the handler: index on `/`, json/png/js content types, 404 on a
  missing file, 404 on `../` traversal.
- Manual, in `samples/` after `publishToMavenLocal`: `generateWebShowcase serveWebShowcase`
  serves the catalogue in a browser; `serveWebShowcase` alone on a clean build fails with
  the message; `--port 9000` works; a second run while the first holds 8090 fails clearly;
  after Ctrl+C the port is free (Gradle's cancellation must actually stop the server —
  verify, don't assume); a run with `--configuration-cache` stores and reuses.
- detekt and `checkKotlinAbi` stay clean (the task is internal, so `plugin.api` is unchanged).

## Left to the builder

Handler class layout and naming, exact log wording, and how the action waits (as long as
cancellation stops the server and frees the port).
