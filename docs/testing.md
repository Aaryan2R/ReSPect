# ReSPect — Test Plan (v1.0)

**Last updated:** 7 December 2026
**Purpose:** define what is tested, how, and what "passing" means for the v1.0 submission. Fill in the results table (section 9) with **real outcomes** as you run the tests.

---

## 1. Objectives

1. Show that every v1.0 command behaves as documented in `docs/commands.md`.
2. Show that the protocol layer handles partial, pipelined, binary and malformed input.
3. Show that expiry is correct and independent of real time.
4. Show that data survives restarts and `kill -9`, and that replay is faithful.
5. Show that concurrent clients cannot corrupt state or lose updates.
6. Give an invigilator a numbered, repeatable evidence trail.

## 2. Test levels

| Level | Scope | Tool | Needs network? |
|---|---|---|---|
| Unit | Parser, writer, commands, store, expiry, AOF classes | JUnit 5 | No |
| Integration | Real server on a free port plus a raw socket client | JUnit 5 | Loopback only |
| Concurrency | Many clients at once | JUnit 5 with virtual threads | Loopback only |
| System / crash | Real process, forced stop, restart | `scripts/crash-test.sh` (Bash) or `scripts/crash-test.ps1` (Windows) | Loopback only |
| Compatibility | Same inputs against real Redis, compare replies | `redis-cli`, manual | Loopback only |
| Acceptance | The demo script end to end | `scripts/demo.sh`, manual | Loopback only |

## 3. Principles

- Tests are deterministic: no reliance on wall-clock time (use `FakeClock`), no fixed ports (bind to port 0), no internet.
- Each test creates its own server, store and temp directory, and cleans up.
- Time-dependent behaviour is tested by **advancing the fake clock**, never by sleeping.
- Test names follow `Component_behaviour_expectedResult`.
- The default `mvn clean verify` needs no `redis-cli` and no network beyond loopback.

## 4. Environment

| Item | Value |
|---|---|
| JDK | 21 (same in IDE, terminal and CI) |
| Build | Maven 3.9+ |
| OS (record yours) | |
| CI | GitHub Actions on Ubuntu and Windows |
| Optional tools | `redis-cli`, `redis-benchmark`, `nc` |

## 5. Test case catalogue

Notation: `\r\n` shown as `⏎`. "Expect" is the observable result.

### 5.1 Protocol (P)

| ID | Input | Expect |
|---|---|---|
| P-01 | `*1⏎$4⏎PING⏎` | One command: `[PING]` |
| P-02 | Inline `PING⏎` | One command: `[PING]` |
| P-03 | Inline `SET  a   b⏎` | `[SET, a, b]` (extra spaces ignored) |
| P-04 | P-01 bytes fed **one byte at a time** | No command until the last byte; then exactly one |
| P-05 | Two complete commands in one buffer | Two commands, in order |
| P-06 | Buffer ends inside a bulk payload | "Need more data"; nothing consumed; completes after the rest arrives |
| P-07 | `*2⏎$4⏎ECHO⏎$4⏎a⏎b⏎` (payload `a⏎b`, 4 bytes) | Argument is exactly `a⏎b` |
| P-08 | `*2⏎$4⏎ECHO⏎$0⏎⏎` | Second argument is the empty string |
| P-09 | `*0⏎` | Ignored; no command |
| P-10 | `*-1⏎` | Ignored; no command |
| P-11 | `*abc⏎` | `ProtocolException` (invalid multibulk length) |
| P-12 | `*1⏎$abc⏎` | `ProtocolException` (invalid bulk length) |
| P-13 | `*1⏎$-5⏎` | `ProtocolException` (invalid bulk length) |
| P-14 | Bulk length 16 MiB + 1 | `ProtocolException` (invalid bulk length) |
| P-15 | `*1⏎:5⏎` | `ProtocolException` (expected `$`, got `:`) |
| P-16 | Bulk payload not followed by CRLF | `ProtocolException` |
| P-17 | Inline line over 64 KiB with no newline | `ProtocolException` (too big inline request) |
| P-18 | Array of 1,025 arguments | `ProtocolException` (invalid multibulk length) |
| P-19 | Writer: simple, error, integer (positive/negative), bulk, null bulk, empty bulk, array, empty array | Exact expected bytes for each |
| P-20 | `encodeCommand` → `RequestParser` with bytes `00`, `FF`, `0D 0A` in an argument | Round trip returns identical bytes |

### 5.2 Commands (C)

| ID | Command sequence | Expect |
|---|---|---|
| C-01 | `PING` | `+PONG` |
| C-02 | `PING hello` | Bulk `hello` |
| C-03 | `PING a b` | `-ERR wrong number of arguments for 'ping' command` |
| C-04 | `ECHO hi` | Bulk `hi` |
| C-05 | `ECHO` | Arity error |
| C-06 | `ping` (lower case) | `+PONG` |
| C-07 | `FOO` | Error starting `-ERR unknown command` |
| C-08 | `SET a 1`, `GET a` | `+OK`, `1` |
| C-09 | `GET missing` | Null bulk |
| C-10 | `SET a 1`, `SET a 2`, `GET a` | `2` |
| C-11 | `SET a 1 NX` (absent), `SET a 2 NX` | `+OK`, null; value stays `1` |
| C-12 | `SET a 1 XX` (absent), then create `a`, `SET a 2 XX` | null, then `+OK` |
| C-13 | `SET a 1 NX XX` | `-ERR syntax error` |
| C-14 | `SET a 1 EX 10 PX 100` | `-ERR syntax error` |
| C-15 | `SET a 1 EX 0` and `EX -5` | `-ERR invalid expire time in 'set' command` |
| C-16 | `SET a 1 EX abc` | `-ERR value is not an integer or out of range` |
| C-17 | `SET a 1 EX` | `-ERR syntax error` |
| C-18 | `SET a 1 FOO` | `-ERR syntax error` |
| C-19 | `SET a 1`, `SET b 1`, `DEL a b c` | `2` |
| C-20 | `DEL missing` | `0` |
| C-21 | `SET a 1`, `EXISTS a a` | `2` |
| C-22 | `EXISTS none` | `0` |
| C-23 | `INCR n`, `INCR n` | `1`, `2` |
| C-24 | `SET n 5`, `INCR n`, `GET n` | `6`, `6` |
| C-25 | `SET n abc`, `INCR n`, `GET n` | Not-an-integer error; value still `abc` |
| C-26 | `INCR` on `+5`, `05`, `5.0`, ` 5` | Not-an-integer error each time |
| C-27 | `SET n 9223372036854775807`, `INCR n` | `-ERR increment or decrement would overflow` |
| C-28 | `DECR missing` | `-1` |
| C-29 | `SET n -9223372036854775808`, `DECR n` | Overflow error |
| C-30 | `SET n -5`, `INCR n` | `-4` |
| C-31 | Three `SET`s, `DBSIZE`, `DEL` one, `DBSIZE` | `3`, then `2` |
| C-32 | `SET a 1 EX 100`, `FLUSHDB`, `DBSIZE`, `TTL a` | `+OK`, `0`, `-2` |
| C-33 | `COMMAND` | `*0` |
| C-34 | `HELLO 3` | Error starting `-ERR unknown command` |
| C-35 | `QUIT` | `+OK`, then the connection is closed |
| C-36 | `INFO` | Bulk containing `respect_version:` and `connected_clients:` |
| C-37 | `SET` a value containing bytes `00` and `FF`, `GET` | Identical bytes |
| C-38 | `SET e ""`, `GET e` | Empty bulk (not null) |
| C-39 | 1 MiB value `SET` then `GET` | Identical |
| C-40 | Key containing spaces (sent as an array) | Works |
| C-41 | `GET` with two arguments | Arity error |
| C-42 | `FLUSHDB ASYNC` and `FLUSHDB SYNC` | `+OK` |

### 5.3 Expiry (E) — all with `FakeClock`

| ID | Scenario | Expect |
|---|---|---|
| E-01 | `SET k v EX 10`; advance 9 s; `GET k` | `v` |
| E-02 | Same; advance to 10 s; `GET k` | Null (lazy delete); `DBSIZE` no longer counts it |
| E-03 | Key with TTL never read; advance past it; run sweep | Key removed without being accessed |
| E-04 | `SET k v EX 10`; `SET k w` | TTL cleared: `TTL k` is `-1` |
| E-05 | `EXPIRE k 10` then `PERSIST k` | `1`, `1`; `TTL k` is `-1` |
| E-06 | `EXPIRE missing 10` | `0` |
| E-07 | `EXPIRE k 0` (key exists) | `1`; key deleted |
| E-08 | `SET n 1 EX 10`; `INCR n` | TTL still present |
| E-09 | `DEL` a key with TTL; recreate it with `SET` | New key has no TTL |
| E-10 | `PEXPIREAT k <time in the past>` | `1`; key deleted immediately |
| E-11 | `TTL` values: missing, no TTL, 9.4 s left, 9.6 s left | `-2`, `-1`, `9`, `10` (rounded to nearest) |
| E-12 | `SET k v PX 1500`; advance 1,499 ms and 1,500 ms | Alive, then gone |
| E-13 | `PERSIST` on a key without TTL | `0` |
| E-14 | `EXPIRE k abc` | Not-an-integer error |

### 5.4 Persistence (A)

| ID | Scenario | Expect |
|---|---|---|
| A-01 | `SET a 1`; restart (replay) | `GET a` is `1` |
| A-02 | `SET a 1`, `DEL a`; restart | `a` absent |
| A-03 | `SET a 1 EX 100` | One `SET a 1 PXAT <absolute>` record is written, not relative `EX` |
| A-04 | `SET a 1 EX 10`; stop; set clock past 10 s; restart | `a` absent (not resurrected) |
| A-05 | `SET a 1 EX 100`; restart 30 s later | `TTL a` is about 70 |
| A-06 | `INCR n` three times; restart | `n` is `3` |
| A-07 | `INCR` on a non-integer (error) | Nothing appended to the file |
| A-08 | `SET a 1 NX` when `a` exists | Nothing appended |
| A-09 | File ends with half a record | Replay succeeds; file truncated to last complete command; warning logged |
| A-10 | Garbage bytes in the middle | Startup fails with a clear message and byte offset |
| A-11 | Startup replay | File size unchanged (nothing re-logged) |
| A-12 | `--no-aof` | No file created; data lost on restart (expected) |
| A-13 | `FLUSHDB`, restart | Database empty |
| A-14 | Run the Bash or PowerShell crash script with `--fsync always` | Script prints PASS after a forced stop and successful replay |
| A-15 | `--fsync always` | File contains the record before the client receives `+OK` |
| A-16 | AOF directory not writable at startup | Clear error; exit non-zero |

### 5.5 Server and concurrency (S)

| ID | Scenario | Expect |
|---|---|---|
| S-01 | Start the server on port 0 | Port assigned; accepts a connection; `PING` works |
| S-02 | Two clients set different keys | Each sees both keys |
| S-03 | **100 clients × 100 `INCR` on the same key** | Final value is exactly `10000` |
| S-04 | Client disconnects mid-command | Server keeps running; other clients unaffected |
| S-05 | Client sends garbage | Protocol error reply; connection closed; server alive |
| S-06 | `QUIT` | Connection closed by the server |
| S-07 | 1 MiB value round trip under load | Identical |
| S-08 | Bulk larger than the limit | Protocol error; connection closed |
| S-09 | Graceful stop under `--fsync everysec` | All acknowledged writes are in the AOF after shutdown |
| S-10 | Port already in use | Clear error message; non-zero exit |
| S-11 | `--max-clients 2`, third client connects | Rejected with `-ERR max number of clients reached` |
| S-12 | Pipelined 1,000 `INCR` in one write | 1,000 replies, in order, values `1..1000` |

### 5.6 CLI client (L)

| ID | Scenario | Expect |
|---|---|---|
| L-01 | `--cli PING` | Prints `PONG`, exit 0 |
| L-02 | Output modes: integer, bulk, nil, array, error | Pretty in a terminal; raw when redirected |
| L-03 | Interactive: `SET "hello world" 1` | Key with a space stored |
| L-04 | Server not running | Clear "could not connect" message; non-zero exit |
| L-05 | Piped file with comments and blank lines | Comments and blanks skipped; each command executed |
| L-06 | `--cli --host` and `--port` flags | Connects to the given address |

### 5.7 Robustness (R)

| ID | Scenario | Expect |
|---|---|---|
| R-01 | Invalid flag value (`--port abc`) | Clear message; non-zero exit |
| R-02 | `--fsync fast` | Clear message listing valid values |
| R-03 | 10,000 keys with TTLs and sweeps | No crash; expired keys removed |
| R-04 | Rapid connect/disconnect loop (1,000×) | No leaked threads or sockets |
| R-05 | Stop server with idle clients connected | Clean exit |

## 6. Compatibility checks against real Redis (manual)

For each command, run the same inputs against real Redis and ReSPect and compare the output.

```bash
redis-cli -p 6379 SET a 1     # real Redis
redis-cli -p 6380 SET a 1     # ReSPect
```

Record any difference in `docs/commands.md` under "Known differences".

The real-Redis comparison and remote Linux CI results must be recorded only after those checks have actually been run. A local JUnit pass is not evidence that every command matches Redis.

## 6.1 Current local verification

| Check | Result | Environment / detail |
|---|---|---|
| `mvn clean verify` | Pass: 60 tests, 0 failures, 0 errors | Windows, JDK 21 |
| Packaged CLI one-shot | Pass | `PING`, `SET`/`GET`, including values with spaces |
| Packaged CLI piped mode | Pass | Comments and blank lines skipped; commands executed in order |
| CLI connection failure | Pass | Clear target address and non-zero exit status |
| `scripts/demo.ps1` | Pass | Bundled CLI tour; process and temporary AOF cleaned up |
| `scripts/crash-test.ps1` | Pass | Forced process stop; `acknowledged` restored after restart; no server left running |
| Native Linux Bash scripts | Not run | No native Linux runtime available in this worktree |
| Real `redis-cli` comparison | Not run | Compatibility remains unverified |
| Remote GitHub Actions | Not run | Workflow is configured, but no remote run was inspected |

## 7. Acceptance criteria for v1.0

| ID | Criterion | Evidence |
|---|---|---|
| AC-1 | Server starts and accepts `redis-cli` and the bundled CLI | S-01, screenshot |
| AC-2 | All v1 commands behave as documented | C-series |
| AC-3 | TTL works (lazy and sweeper) | E-series |
| AC-4 | Data survives `kill -9` under `--fsync always` | A-14 |
| AC-5 | Concurrent clients give correct results | S-03, S-12 |
| AC-6 | Malformed input never crashes the server | P-11 to P-18, S-05 |
| AC-7 | `mvn clean verify` passes on Linux and Windows | CI screenshot |
| AC-8 | Documentation complete | Docs folder, report |
| AC-9 | Demo runs end to end | `scripts/demo.sh` |
| AC-10 | Author can explain all concepts | Viva |

## 8. Manual demo test script

1. Start: `java -jar target/respect.jar --port 6380 --fsync always`.
2. `PING`, `ECHO hi`.
3. `SET greeting hello`, `GET greeting`, `SET greeting world`, `GET greeting`.
4. `INCR visits` ×3, `DECR visits`, `GET visits`.
5. `SET temp bye EX 5`, `TTL temp`, wait 6 s, `GET temp`, `TTL temp`.
6. `EXISTS greeting visits nope`, `DEL visits`, `DBSIZE`.
7. `INCR greeting` (error expected).
8. `kill -9` the server; restart it; `GET greeting`, `DBSIZE`.
9. `FLUSHDB`, `DBSIZE`.

## 9. Results table (fill in with real outcomes)

| ID | Date | Result (Pass/Fail) | Notes / fix |
|---|---|---|---|
| P-01 | | | |
| P-02 | | | |
| *(one row per test case; copy IDs from section 5)* | | | |

Summary to fill in for the report:

| Series | Total | Passed | Failed | Notes |
|---|---:|---:|---:|---|
| Protocol (P) | 20 | | | |
| Commands (C) | 42 | | | |
| Expiry (E) | 14 | | | |
| Persistence (A) | 16 | | | |
| Server (S) | 12 | | | |
| CLI (L) | 6 | | | |
| Robustness (R) | 5 | | | |

## 10. Defect log

| # | Date | Found by (test ID) | Description | Severity | Status | Fix commit |
|---|---|---|---|---|---|---|
| | | | | | | |

## 11. Quality goals

| Goal | Target |
|---|---|
| All tests in `mvn clean verify` | Green on a clean clone, Linux and Windows |
| Parser, expiry and AOF logic | Every branch covered by at least one test (aim; measure if you add a coverage tool) |
| Flaky tests | None; fix or delete any test that fails intermittently |
| Test run time | Short enough to run before every commit |

## 12. Workflow

1. Write the test with (or just before) the feature.
2. Run `mvn clean verify` before every commit.
3. For a bug: first write a failing test that reproduces it, then fix it.
4. Re-run compatibility checks when a command changes.
5. Update the results table before submission.
