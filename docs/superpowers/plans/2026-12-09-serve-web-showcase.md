# serveWebShowcase Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A root `serveWebShowcase` task that serves `<root>/build/generated/arkive/showcase/` on localhost, prints the URL, and blocks until stopped; docs and skills point at it.

**Architecture:** A dependency-free `ShowcaseServer` (JDK `com.sun.net.httpserver.HttpServer` + a static-file handler) holds all HTTP behaviour and is unit-tested on its own. A thin `ServeWebShowcaseTask` checks the output exists, starts the server, logs the URL and waits for cancellation. One registration helper is called from both root-task paths in `ArkivePlugin`.

**Tech Stack:** Kotlin (explicit API mode, JDK 17 bytecode), Gradle task API, JUnit 4 (`libs.junit`, `TemporaryFolder` style as in `UiTreeGrabberTest`).

**Spec:** `docs/superpowers/specs/2026-12-09-serve-web-showcase-design.md`

## Global Constraints

- JDK 17 floor: no `SimpleFileServer` / `jwebserver` (JDK 18+). Use `com.sun.net.httpserver.HttpServer`.
- No new dependencies anywhere (plugin `build.gradle.kts` untouched).
- Everything new is `internal`; `plugin/api/plugin.api` must not change (`checkKotlinAbi` green).
- Task name `serveWebShowcase`, group `arkive` (`GenerateWebShowcaseTask.GROUP`), default port **8090**, option `--port`.
- Bind `127.0.0.1` only. `Cache-Control: no-store` on every response.
- `mustRunAfter(generateWebShowcase)` — never `dependsOn`. `doNotTrackState(...)` — never up-to-date, never cached.
- The task action must not touch `project` (configuration cache).
- The task prints the URL; it does NOT open a browser.
- detekt: zero issues (trailing commas, no labeled expressions).
- Republish (`./gradlew publishToMavenLocal`) before any samples check; run samples tasks from `samples/` with its own wrapper.

## Review Focus

1. **Ctrl+C / Studio stop actually frees the port** — expectation: a second `serveWebShowcase` right after cancelling starts fine. Pinned by Task 2's manual cancellation step.
2. **Query strings and encoded paths** (`/index.html?v=2`, `/a%20b.png`) — expectation: served as the decoded path, query ignored. Pinned by `queryStringIsIgnored` and `encodedPathIsDecoded` in Task 1.
3. **Port already in use** — expectation: a clear failure naming `--port`, not a stack trace. Pinned by `secondServerOnSamePortFailsToBind` (Task 1) + the manual double-run step (Task 2).
4. **Traversal outside the showcase dir** (`/../secret.txt`, `/%2e%2e/secret.txt`) — expectation: 404, never the file. Pinned by `traversalIsRejected` in Task 1.
5. **Configuration cache on** — expectation: `serveWebShowcase --configuration-cache` stores, and a second run reuses. Pinned by Task 2's manual configuration-cache step.

---

### Task 1: ShowcaseServer

**Files:**
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/services/ShowcaseServer.kt`
- Test: `plugin/src/test/java/com/infinum/arkive/plugin/services/ShowcaseServerTest.kt`

**Interfaces:**
- Produces:
  - `internal class ShowcaseServer(root: File, port: Int)`
  - `fun start(): Int` — binds `127.0.0.1:port` (port 0 = ephemeral), starts serving, returns the bound port. Throws `java.net.BindException` when the port is taken.
  - `fun stop()` — stops immediately (`server.stop(0)`), idempotent.
  - `companion object { const val HOST = "127.0.0.1" }`

Handler behaviour (GET and HEAD; anything else → 405):
- Path = `exchange.requestURI.path` (already decoded, query excluded).
- Resolve against `root.canonicalFile`; if the canonical target is not inside root → 404.
- Directory → its `index.html`; missing file → 404.
- Content types: `html`→`text/html; charset=utf-8`, `js`→`text/javascript; charset=utf-8`, `css`→`text/css; charset=utf-8`, `json`→`application/json; charset=utf-8`, `png`→`image/png`, `svg`→`image/svg+xml`, else `application/octet-stream`.
- Every response carries `Cache-Control: no-store`.
- Use a small fixed executor (e.g. `Executors.newFixedThreadPool(4)` with daemon threads) shut down in `stop()`.

- [ ] **Step 1: Write the failing tests**

Fixture in `@Before`: `root = folder.newFolder("showcase")` containing `index.html` (`<html>arkive</html>`), `arkive-showcase.json` (`{}`), `app.js`, `sample/images/shot.png` (any bytes), `a b.png`; plus `folder.root/secret.txt` OUTSIDE root. Start `ShowcaseServer(root, 0)`, keep the port, `stop()` in `@After`. Requests via `HttpURLConnection` to `http://127.0.0.1:<port>`.

```kotlin
@Test fun rootServesIndex()              // GET "/" → 200, body "<html>arkive</html>", Content-Type starts with "text/html"
@Test fun jsonHasJsonContentType()        // GET "/arkive-showcase.json" → 200, Content-Type starts with "application/json"
@Test fun nestedPngIsServed()             // GET "/sample/images/shot.png" → 200, "image/png", bytes equal
@Test fun jsHasJavascriptContentType()    // GET "/app.js" → Content-Type starts with "text/javascript"
@Test fun missingFileIs404()              // GET "/nope.json" → 404
@Test fun traversalIsRejected()           // GET "/../secret.txt" and "/%2e%2e/secret.txt" → 404 each (build the URL with java.net.URL(String) so the raw path is sent)
@Test fun queryStringIsIgnored()          // GET "/index.html?v=2" → 200, index body
@Test fun encodedPathIsDecoded()          // GET "/a%20b.png" → 200
@Test fun responsesAreNotCached()         // GET "/" → header Cache-Control == "no-store"
@Test fun postIsRejected()                // POST "/" → 405
@Test fun secondServerOnSamePortFailsToBind() // ShowcaseServer(root, port).start() → assertThrows(BindException::class.java)
@Test fun stopReleasesThePort()           // stop(); ShowcaseServer(root, port).start() == port (then stop it)
```

Note for `traversalIsRejected`: `HttpURLConnection` may normalise `..` client-side; if it does, send the request line over a raw `java.net.Socket` (`GET /../secret.txt HTTP/1.1\r\nHost: x\r\n\r\n`) and assert the status line contains ` 404 `.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :plugin:test --tests '*ShowcaseServerTest'`
Expected: compilation FAIL — `ShowcaseServer` unresolved.

- [ ] **Step 3: Implement `ShowcaseServer` per the Interfaces block**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew :plugin:test --tests '*ShowcaseServerTest'`
Expected: 12 tests PASS.

- [ ] **Step 5: Lint**

Run: `./gradlew :plugin:detekt`
Expected: BUILD SUCCESSFUL, zero issues.

- [ ] **Step 6: Commit**

```bash
git add plugin/src/main/java/com/infinum/arkive/plugin/services/ShowcaseServer.kt plugin/src/test/java/com/infinum/arkive/plugin/services/ShowcaseServerTest.kt
git commit -m "Add ShowcaseServer static file server for the web showcase"
```

---

### Task 2: ServeWebShowcaseTask + registration

**Files:**
- Create: `plugin/src/main/java/com/infinum/arkive/plugin/tasks/ServeWebShowcaseTask.kt`
- Modify: `plugin/src/main/java/com/infinum/arkive/plugin/ArkivePlugin.kt` (eager root registration ~line 36; `addRootTasks` ~line 311)
- Test: `plugin/src/test/java/com/infinum/arkive/plugin/tasks/ServeWebShowcaseTaskTest.kt`

**Interfaces:**
- Consumes: `ShowcaseServer(root, port).start(): Int`, `.stop()`, `ShowcaseServer.HOST` (Task 1); `GenerateWebShowcaseTask.NAME`, `.GROUP`, `.FD_GENERATED`.
- Produces:
  - `internal abstract class ServeWebShowcaseTask : DefaultTask()`
    - `@get:Internal abstract val showcaseDirectory: DirectoryProperty`
    - `@get:Input @get:Option(option = "port", description = "Port to serve on (default 8090)") abstract val port: Property<String>` — String because `@Option` on `Property<Int>` is not supported; parse with `toIntOrNull()` and fail clearly on a bad value. Convention `"8090"`.
    - `companion object { const val NAME = "serveWebShowcase"; const val DESCRIPTION = "Serves the generated Arkive web showcase on localhost"; const val DEFAULT_PORT = "8090" }`
  - `internal fun missingShowcaseMessage(showcaseDir: File): String?` (top-level in the task file) — `null` when `File(showcaseDir, "arkive-showcase.json")` exists, otherwise exactly:
    `"No Arkive showcase at ${showcaseDir.path} — run ./gradlew generateWebShowcase first (or both: ./gradlew generateWebShowcase serveWebShowcase)."`
  - In `ArkivePlugin`: `private fun registerServeTask(rootProject: Project)` — registers the task (group, description, `showcaseDirectory` = `rootProject.layout.buildDirectory.dir(GenerateWebShowcaseTask.FD_GENERATED)`, `port.convention(DEFAULT_PORT)`, `mustRunAfter(GenerateWebShowcaseTask.NAME)`, `doNotTrackState("Serves files until stopped; never up-to-date")`).

Task action:
1. `missingShowcaseMessage(dir)?.let { throw GradleException(it) }`.
2. `ShowcaseServer(dir, port).start()`; on `BindException` throw `GradleException("Port $port is already in use — stop the other server or pass a different one: ./gradlew serveWebShowcase --port 9000")`.
3. `logger.lifecycle("Arkive showcase: http://localhost:$boundPort/ (Ctrl+C to stop)")`.
4. Block until the thread is interrupted (`while (true) Thread.sleep(...)` inside `try`, catch `InterruptedException` and restore the interrupt flag); `finally { server.stop() }`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun missingShowcaseNamesTheGenerateTask() // empty dir → message != null, contains "generateWebShowcase" and the dir path
@Test fun presentShowcaseHasNoMessage()          // dir with arkive-showcase.json → null
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew :plugin:test --tests '*ServeWebShowcaseTaskTest'`
Expected: compilation FAIL — `missingShowcaseMessage` unresolved.

- [ ] **Step 3: Implement `ServeWebShowcaseTask` per the Interfaces block**

- [ ] **Step 4: Register it from both root paths**

Call `registerServeTask(project)` in the eager root branch of `apply` (beside the `generateWebShowcase` registration), and in `addRootTasks` inside the same `projectsEvaluated` block, guarded by `rootProject.tasks.findByName(ServeWebShowcaseTask.NAME) == null` — same pattern as the existing guard.

- [ ] **Step 5: Run the plugin build**

Run: `./gradlew :plugin:build`
Expected: BUILD SUCCESSFUL (tests, detekt, `checkKotlinAbi` — `plugin.api` unchanged; if `checkKotlinAbi` complains, something leaked as public: fix the visibility, do not update the dump).

- [ ] **Step 6: Verify end to end in the samples**

```
./gradlew publishToMavenLocal
cd samples
./gradlew clean
./gradlew serveWebShowcase --refresh-dependencies     # Expected: FAIL with the "No Arkive showcase at … run ./gradlew generateWebShowcase first" message
./gradlew generateWebShowcase serveWebShowcase        # run in background; Expected log: "Arkive showcase: http://localhost:8090/ (Ctrl+C to stop)"
curl -sI http://localhost:8090/ ; curl -s http://localhost:8090/arkive-showcase.json | head -c 200   # 200 + no-store; JSON body
./gradlew serveWebShowcase                            # while the first runs; Expected: FAIL "Port 8090 is already in use … --port 9000"
```
Then open `http://localhost:8090/` in a browser and confirm the catalogue renders with images.

- [ ] **Step 7: Verify cancellation frees the port**

Run `./gradlew serveWebShowcase` in the foreground, press Ctrl+C, then immediately `lsof -nP -iTCP:8090 -sTCP:LISTEN` (expected: no output) and `./gradlew serveWebShowcase --port 8090` starts again. If the port stays held, Gradle did not interrupt the task thread: make the wait observe cancellation (e.g. poll and stop when the daemon's client disconnects) before moving on — do not ship a server that outlives Ctrl+C.

- [ ] **Step 8: Verify the option and the configuration cache**

```
./gradlew serveWebShowcase --port 9000 --configuration-cache   # Expected: URL on :9000, "Configuration cache entry stored."; Ctrl+C
./gradlew serveWebShowcase --port 9000 --configuration-cache   # Expected: "Reusing configuration cache."; Ctrl+C
./gradlew serveWebShowcase --port abc                          # Expected: clear failure about the port value
```

- [ ] **Step 9: Commit**

```bash
git add plugin/src/main/java/com/infinum/arkive/plugin/tasks/ServeWebShowcaseTask.kt plugin/src/main/java/com/infinum/arkive/plugin/ArkivePlugin.kt plugin/src/test/java/com/infinum/arkive/plugin/tasks/ServeWebShowcaseTaskTest.kt
git commit -m "Add serveWebShowcase root task"
```

---

### Task 3: Docs and skills

**Files:**
- Modify: `README.md:173-181` ("Generate and view")
- Modify: `.agents/skills/setup/SKILL.md:205-216` (serve/open steps) and the troubleshooting table (~line 237)
- Modify: `.agents/skills/_shared/references/arkive-cheatsheet.md:40` (tasks table) and `:122` (Aggregated site row)
- Modify: `CLAUDE.md:63-66` (samples pipeline command) and the plugin bullet in "Architecture" that lists registered tasks
- Modify: `CLAUDE-README.md:495-496` ("To view")

- [ ] **Step 1: README** — "Generate and view" becomes:
  `./gradlew generateWebShowcase serveWebShowcase` → opens nothing, prints `http://localhost:8090/`; `./gradlew serveWebShowcase` alone re-serves the last build; `--port 9000` to change the port; Ctrl+C stops it. Keep the Android Studio "Open In → Browser" line as the no-terminal alternative and the `file://` explanation.

- [ ] **Step 2: setup skill** — step 3 becomes: run `./gradlew serveWebShowcase` **in the background** (it blocks until stopped) and wait for the `Arkive showcase: http://localhost:8090/` line. Fallback: if Gradle reports the task is not found (installed Arkive predates it), use `cd build/generated/arkive/showcase && python3 -m http.server 8090`. Step 4 keeps opening `http://localhost:8090` for the user and telling them how to stop it (stop the background Gradle command / Ctrl+C). Troubleshooting: blank-page row → "serve it with `./gradlew serveWebShowcase`"; new row "`Port 8090 is already in use`" → another server is running; stop it or pass `--port 9000`.

- [ ] **Step 3: cheatsheet** — add row `| serveWebShowcase | Root: serves <root>/build/generated/arkive/showcase/ at http://localhost:8090/ until stopped (--port to change); serves the last build, never regenerates |` after `generateWebShowcase`; Aggregated site row → "serve with `./gradlew serveWebShowcase`; `file://` fails — the JSON is fetched".

- [ ] **Step 4: CLAUDE.md / CLAUDE-README.md** — replace the python instructions with `./gradlew serveWebShowcase` (from `samples/` for the sample pipeline); in the plugin bullet add `serveWebShowcase` (blocking localhost server, `mustRunAfter` generateWebShowcase, registered on both root paths).

- [ ] **Step 5: Check nothing still points at python as the primary path**

Run: `grep -rn "http.server" README.md CLAUDE.md CLAUDE-README.md .agents/skills`
Expected: only the setup skill's explicit fallback line.

- [ ] **Step 6: Commit**

```bash
git add README.md CLAUDE.md CLAUDE-README.md .agents/skills
git commit -m "Document serveWebShowcase in README, skills and repo docs"
```
