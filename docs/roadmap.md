# ReSPect — Roadmap: Versions and Stages

**Baseline:** 7 December 2026
**Goal of v1.0:** a complete, working, well-documented project that can be submitted as a first-semester Core Java mini project and defended in a viva. Everything harder is deliberately moved to later versions.

> Status below reflects the current implementation and checks actually performed. A local pass does not imply remote CI or real-Redis compatibility has been verified.

---

## 1. Versions at a glance

| Version | Codename | Purpose | Contents |
|---|---|---|---|
| **v1.0** | Foundation | **College submission.** Small, solid, fully explainable | RESP2, TCP server, strings, TTL, AOF persistence, bundled CLI, tests and docs; final external/submission checks remain |
| **v1.1** | Compatibility and polish | Post-submission quick wins | Extra string commands, `KEYS`, `TYPE`, `SELECT 0`, inline-mode quoting, benchmarks, client-library testing, `--aof-repair` |
| **v2.0** | Data structures and observability | The "hard but impressive" release | Lists, hashes, `WRONGTYPE`, min-heap expiry, AOF compaction, Swing dashboard, richer `INFO`, idle timeouts |
| **v3.0** | Advanced | Stretch goals | Pub/Sub, `MULTI`/`EXEC`, `maxmemory` + LRU eviction, RESP3, `AUTH`, replication |

### Why v1.0 is scoped this way

| Decision | Reason |
|---|---|
| Strings only | Covers every rubric concept; a smaller surface means fewer bugs and a project you can fully explain |
| Keep AOF persistence | It is the headline demo (kill, restart, data survives) and satisfies the file-handling requirement |
| Keep TTL | Shows time handling and background threads, and it interacts with persistence in interesting ways |
| Keep the single executor thread | It is simpler than locking and is a strong viva answer |
| Defer lists/hashes/dashboard/compaction | They add volume, not new concepts, and risk the deadline |
| Add a bundled CLI client | Invigilators may not have `redis-cli`; works on any machine with Java |
| Add a written test plan and project report | These are what a college evaluates as a "proper project" |

## 2. What a college evaluation usually looks for

General guidance: check your department's exact format and rubric.

| Expectation | How ReSPect meets it |
|---|---|
| Clear problem statement and objectives | `docs/project-report.md`, chapters 1–3 |
| Proper design with diagrams | `docs/architecture.md` (class, sequence, component diagrams) |
| Core Java concepts used meaningfully | Concept table in `README.md` and `docs/viva-guide.md` |
| A working demonstration | `scripts/demo.sh`, `scripts/crash-test.sh`, bundled CLI |
| Data storage using JDBC or files | AOF file handling |
| Testing evidence | `docs/testing.md` with numbered test cases and a results table |
| Documentation and report | Docs folder plus the report |
| Ability to explain | `docs/viva-guide.md` |

## 3. v1.0 stages

Eight stages, each ending in something that runs. **Submission-ready line = Stages 0 to 4 plus Stage 7.** Stages 5 and 6 add polish and proof; trim them if time is short.

| Stage | Name | Outcome | Status |
|---|---|---|---|
| **S0** | Foundation | Maven build, package skeleton, CI configuration and config parsing | Complete locally; CI workflow not run remotely |
| **S1** | Protocol | RESP2 request parser, reply encoder and unit tests | Complete |
| **S2** | Server and command framework | TCP server, executor, command registry and core commands | Complete |
| **S3** | Counters, keys and expiry | Counters, key commands, TTL and expiry engine | Complete |
| **S4** | Persistence | AOF writer, fsync policies, replay, tail repair and crash recovery | Implemented; Windows forced-crash verified; Bash script not run on Linux |
| **S5** | Client and tooling | Bundled CLI, scripts, `INFO`, `COMMAND`/`HELLO` | Implemented; real `redis-cli` comparison remains |
| **S6** | Quality and hardening | Integration/concurrency tests, limits, edge cases and shutdown | Locally verified; remote CI and Redis comparison remain |
| **S7** | Submission | Report, screenshots, slides, demo rehearsal and release | Requires real submission details and evidence; not fabricated |

### Stage 0 — Foundation (about 1 day)

**Goal:** a repo that builds and tests on every push.

- [ ] Create the GitHub repo `respect`; add the docs, `LICENSE`, `.gitignore`, `pom.xml`, `ci.yml`
- [ ] `mvn clean verify` passes with a first trivial test
- [ ] Package skeleton: `app`, `protocol`, `server`, `command`, `store`, `persistence`, `client`, `error`, `util`
- [ ] `Main` prints usage for `--help` and version for `--version`
- [ ] `Config`: parse and validate flags (`--port`, `--bind`, `--aof-file`, `--fsync`, `--no-aof`, `--max-clients`, `--log-level`); invalid input prints a clear error and exits non-zero
- [ ] Logging set up with `java.util.logging`
- [ ] `Clock` interface with `SystemClock`

**Exit criteria:** CI is green on Linux and Windows; `java -jar target/respect.jar --help` works.
**Pitfalls:** forgetting `Main-Class` in the manifest; JDK version mismatch between IDE and terminal.

### Stage 1 — Protocol (about 3 days)

**Goal:** turn bytes into commands and replies into bytes, correctly.

- [ ] `RespBuffer`: growable byte buffer with a read position
- [ ] `RequestParser`: array-of-bulk-strings requests and inline commands; returns "need more data" without consuming partial input
- [ ] `RespValue` types (`SimpleString`, `ErrorReply`, `IntegerReply`, `BulkString`, `ArrayReply`) and `RespWriter` (overloaded `write` methods, `encodeCommand`)
- [ ] `ReplyParser` (client side; used by the CLI and tests)
- [ ] Protocol limits (max args, max bulk size, max inline length) and `ProtocolException`
- [ ] Tests P-01 to P-20 from `docs/testing.md`

**Exit criteria:** every protocol test passes, including the byte-at-a-time and pipelined cases.
**Pitfalls:** using `String` instead of `byte[]` (breaks binary data); off-by-two when skipping the trailing `\r\n`; consuming bytes before knowing the command is complete.

### Stage 2 — Server and command framework (about 4 days)

**Goal:** `redis-cli` can connect and run basic commands.

- [ ] `Server`: bind, accept loop, `max-clients` check, clean stop
- [ ] `ClientHandler`: read chunk → parse all complete commands → submit each → write replies → flush once per batch
- [ ] `CommandExecutor`: single thread, queue, `submit(...)` returns a future of reply bytes
- [ ] `Command` (abstract), `CommandContext`, `CommandResult`, `CommandRegistry`, central arity check, unknown-command reply
- [ ] Commands: `PING`, `ECHO`, `QUIT`, `SET` (options `EX`, `PX`, `NX`, `XX`), `GET`, `DEL`, `EXISTS`
- [ ] `Store` with `Value`/`StringValue`
- [ ] Error mapping: `CommandException` becomes a `-ERR` reply; unexpected exceptions are logged and become `-ERR internal error`
- [ ] Tests C-01 to C-22, S-01, S-02, S-04

**Exit criteria:** `redis-cli -p 6380 PING` returns `PONG`; two pipelined commands in one packet get two replies in order.
**Pitfalls:** blocking the executor with socket I/O (do I/O only in handlers); returning replies out of order; reading with `read()` one byte at a time (slow).

### Stage 3 — Counters, keys and expiry (about 4 days)

**Goal:** a useful key-value store with self-expiring keys.

- [ ] `INCR`, `DECR` with strict integer parsing and overflow detection
- [ ] `DBSIZE`, `FLUSHDB`
- [ ] Expiry model: `Map<String, Long> expiresAt` in `Store`, lazy check on every access
- [ ] `EXPIRE` (including non-positive values deleting the key), `PEXPIREAT`, `TTL`, `PERSIST`
- [ ] `SET` clears an existing TTL; `SET ... EX/PX` sets one
- [ ] Sweeper: a scheduled task that enqueues a sweep onto the executor about once per second
- [ ] `FakeClock` in tests
- [ ] Tests C-23 to C-32, E-01 to E-12

**Exit criteria:** all expiry tests pass without any `Thread.sleep`.
**Pitfalls:** `Long.parseLong` accepts `+5` and leading zeros while Redis does not; forgetting to remove the expiry entry when a key is deleted; sweeping on a separate thread (it must run through the executor).

### Stage 4 — Persistence (about 4 days)

**Goal:** data survives restarts and `kill -9`.

- [ ] `FsyncPolicy` enum, `AofWriter` (`FileChannel`, append, force), `AofFlusher` for `everysec`
- [ ] Executor appends replay-safe records after each successful write command (see `docs/persistence.md`)
- [ ] `SET` TTLs persisted as one `SET ... PXAT <deadline>` record; `EXPIRE` uses absolute `PEXPIREAT`
- [ ] `AofReplayer`: replay at startup with a `replaying` flag so nothing is re-logged
- [ ] Truncated-tail repair; clear fatal error for mid-file corruption
- [ ] AOF I/O failure policy (fatal: log, shut down)
- [ ] Shutdown hook flushes and closes the AOF
- [ ] Bash and Windows PowerShell forced-crash scripts pass
- [ ] Tests A-01 to A-14

**Exit criteria:** kill the server with `kill -9` under `--fsync always`; after restart every acknowledged write is present.
**Pitfalls:** logging before applying; logging commands that failed; logging during replay; Windows refusing to delete a file that is still open.

### Stage 5 — Client and tooling (about 3 days)

**Goal:** easy to demo on any machine.

- [ ] `CliClient`: one-shot mode, interactive prompt, and piped-stdin mode; double-quote tokenizing; `redis-cli`-style output
- [ ] `INFO` (basic), `COMMAND` (empty array), `HELLO` (error)
- [ ] Demo works with the bundled client and, when installed, `redis-cli`; platform crash scripts pass
- [ ] Verify against real `redis-cli` (including interactive mode startup commands)
- [ ] Tests L-01 to L-06, C-33 to C-36

**Exit criteria:** the same demo works with the real `redis-cli` and the bundled CLI.

### Stage 6 — Quality and hardening (about 3 days)

**Goal:** it does not fall over.

- [ ] Concurrency test S-03 (many clients `INCR` the same key; exact total)
- [ ] Robustness tests: abrupt disconnects, malformed input, oversized values (S-04 to S-10, R-series)
- [ ] Protocol limits enforced; `max-clients` enforced
- [ ] Graceful shutdown: stop accepting, drain, flush, exit
- [ ] Remove debug output; consistent log messages; no values logged at `INFO`
- [ ] Optional: a simple `redis-benchmark` run recorded in `docs/benchmarks.md`
- [ ] Compare reply formats for every command with real Redis

**Exit criteria:** `mvn clean verify` is green on Linux and Windows; test results table in `docs/testing.md` is filled with real results.

### Stage 7 — Submission (about 3 days)

**Goal:** package it so it gets approved.

- [ ] Fill `docs/project-report.md` placeholders (results, screenshots, your details)
- [ ] Capture screenshots listed in the report appendix
- [ ] Prepare slides from the outline in `docs/viva-guide.md`
- [ ] Rehearse the demo three times, including a failure fallback
- [ ] Update README status boxes, `CHANGELOG.md`, tag `v1.0.0`, attach `respect.jar` to a GitHub Release
- [ ] Prepare the submission copy (zip of the repo, printed report if required)
- [ ] Viva rehearsal with the question list

**Exit criteria:** the submission-ready checklist (section 7) is fully ticked.

## 4. Schedule

### Standard plan (about 5 weeks)

| Week | Stages | Done when |
|---|---|---|
| 0 | Weekend spike + S0 | `redis-cli` talks to a throwaway server; repo and CI live |
| 1 | S1 | Protocol tests green |
| 2 | S2 | `redis-cli` runs `SET`/`GET` |
| 3 | S3 | TTL works with fake-clock tests |
| 4 | S4 | Crash test passes |
| 5 | S5, S6, S7 | Report, demo and tag ready |
| Buffer | Slack | Never skip S7 |

### Emergency plan (about 3 weeks)

| Cut | Keep |
|---|---|
| Skip S6 beyond the concurrency test | S0–S4 in full |
| Skip `INFO` details and the optional benchmark | Bundled CLI in its simplest form (one-shot mode) |
| Do the report alongside S3 and S4 | `scripts/crash-test.sh` and the demo |

### Weekend spike (before S0, about 2 days)

Prove you are comfortable with raw TCP streams in plain Java:

- [ ] Listen on port 6380, one virtual thread per connection
- [ ] Parse a RESP array; reply to `PING` and `ECHO`
- [ ] `SET` / `GET` on a `HashMap`
- [ ] `redis-cli -p 6380 ping` works; so does `printf 'PING\r\nPING\r\n' | nc localhost 6380` (two replies)

**Green light:** done in about 2 days. **Red flag:** stuck on stream framing for 3+ days; ask for help or reduce scope. The spike code is throwaway.

## 5. Working rules

1. After every stage, `mvn clean verify` passes and the server runs.
2. Write tests **with** the code, especially for the parser, expiry and AOF.
3. One class, one job. Commands never touch sockets; the parser never touches the store.
4. No runtime dependencies. Test dependency: JUnit only.
5. Compare behaviour with real Redis for every command.
6. Small commits with clear messages (`feat:`, `fix:`, `test:`, `docs:`, `build:`); work on `feature/*` branches and merge to `main` when tests pass.
7. Tick README and `commands.md` boxes in the same commit as the feature.
8. Write the core yourself (parser, store, expiry, AOF). Use tools to review and explain, not to produce code you cannot defend.

## 6. Definition of done (per stage)

- Works end to end, including error paths.
- Automated tests for the new logic; CI green on Linux and Windows.
- Reply formats compared with real Redis where applicable.
- Docs and checkboxes updated.
- No debug output, secrets or data files committed.

## 7. v1.0 submission-ready checklist

**Functionality**
- [ ] Server starts, accepts clients, and stops cleanly
- [ ] All 18 v1 commands behave as in `docs/commands.md`
- [ ] TTL works (lazy and sweeper)
- [ ] Data survives `kill -9` under `--fsync always`
- [ ] Concurrent clients produce correct results
- [ ] Malformed input does not crash the server

**Quality**
- [ ] `mvn clean verify` green from a clean clone
- [ ] CI green on Linux and Windows
- [ ] Test results table filled with real outcomes
- [ ] Code commented where logic is not obvious; no dead code

**Documentation and submission**
- [ ] README accurate; status boxes ticked honestly
- [ ] Report complete: no `[TO FILL]` markers left
- [ ] Screenshots captured
- [ ] Slides ready; demo rehearsed three times
- [ ] Tagged `v1.0.0`; jar attached to the release
- [ ] Backup plan ready: pre-recorded demo video, copy of the jar on a USB drive

## 8. Risks (v1.0)

| Risk | Likelihood | Impact | Mitigation |
|---|---|---|---|
| Protocol framing bugs | High | High | Parser designed first; byte-at-a-time tests |
| Scope creep ("just one more command") | High | High | v1 command list is frozen; ideas go to the v1.1+ list |
| AOF replay produces wrong state | Medium | High | Absolute TTLs, replay-equals-state tests, crash script |
| Concurrency bugs | Medium | High | Single executor thread; no shared mutable state elsewhere; stress test |
| Virtual-thread surprises | Low–medium | Medium | Keep I/O in handlers; fallback: swap in a cached thread pool (one line) |
| Demo machine lacks JDK 21 or `redis-cli` | Medium | High | Bundled CLI; pre-built jar; pre-recorded video |
| Time runs out before report | Medium | High | Write report sections as each stage finishes |
| Cannot explain code in viva | Medium | High | Write the core yourself; rehearse with `docs/viva-guide.md` |

## 9. Later versions

### v1.1 — Compatibility and polish
- [ ] `INCRBY`, `DECRBY`, `APPEND`, `STRLEN`, `MSET`, `MGET`, `PEXPIRE`, `PTTL`, `KEYS`, `TYPE`, `SELECT 0`
- [ ] Quoting support in the inline parser
- [ ] `redis-benchmark` runs, recorded honestly in `docs/benchmarks.md`
- [ ] Test with real client libraries (for example Python `redis`, Java Jedis) and fix handshake differences
- [ ] `--aof-repair` option for mid-file corruption
- [ ] Idle-client timeout

### v2.0 — Data structures and observability
- [ ] Introduce `ListValue` and `HashValue`; `WRONGTYPE` handling everywhere
- [ ] Lists: `LPUSH`, `RPUSH`, `LPOP`, `RPOP`, `LRANGE`, `LLEN`
- [ ] Hashes: `HSET`, `HGET`, `HGETALL`, `HDEL`, `HLEN`, `HEXISTS`
- [ ] Min-heap expiry index (replaces the periodic scan)
- [ ] AOF compaction (compact on startup, then background rewrite)
- [ ] Swing dashboard (`--gui`): clients, ops/sec, keys, recent commands
- [ ] Richer `INFO`, metrics, structured logging
- [ ] AOF failure handling that degrades to read-only instead of shutting down

### v3.0 — Advanced
- [ ] `PUBLISH` / `SUBSCRIBE`
- [ ] `MULTI` / `EXEC` / `DISCARD`
- [ ] `maxmemory` with LRU eviction
- [ ] RESP3 (`HELLO 3`)
- [ ] `AUTH` / `requirepass`
- [ ] Replication: a follower that streams the leader's logged commands
- [ ] `SCAN`

## 10. Progress tracker

| Stage | Status | Notes |
|---|---|---|
| Spike | Not tracked | Full implementation followed the staged plan |
| S0 | Complete locally | Build, packaging and configuration implemented; remote CI not checked |
| S1 | Complete | RESP parser, writer and tests implemented |
| S2 | Complete | Server and command framework implemented |
| S3 | Complete | Commands, TTL and sweeper implemented |
| S4 | Implemented; Linux script unverified | AOF replay and Windows hard-crash recovery verified |
| S5 | Implemented; compatibility pending | Bundled CLI and scripts implemented; real `redis-cli` comparison not run |
| S6 | Locally verified; external checks pending | `mvn clean verify` passes locally; Linux CI not run |
| S7 | Pending user evidence | Personal report fields, screenshots, slides, rehearsal and release are not available in this worktree |
