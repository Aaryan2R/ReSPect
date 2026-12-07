# ReSPect — Persistence (Append-Only File)

How ReSPect keeps data across restarts and crashes.
**Last updated:** 7 December 2026

---

## 1. The problem

All data lives in memory. When the process stops, memory is gone. Persistence means writing enough information to disk that the in-memory state can be rebuilt after a restart or a crash.

## 2. The approach: an append-only file (AOF)

Every **successful write command** is appended to a file. On startup the file is read from the beginning and every command is re-executed, rebuilding the state. This is the same idea as Redis's AOF.

| Why this approach | Detail |
|---|---|
| Simple | Appending to a file is easy to implement and reason about |
| Reuses existing code | The log is stored in RESP, so the same `RequestParser` that reads client input also reads the log |
| Human-readable | You can open the file and read it |
| Crash-friendly | Appends rarely damage earlier data; at worst the last record is incomplete |
| Easy to test | "Log, replay, compare state" is a clean test |

**Trade-offs:** the file grows without bound (until compaction in v2.0), replay takes time proportional to the log length, and the file is not encrypted.

## 3. Log format

Each record is a command encoded as a RESP array of bulk strings, exactly as a client would send it:

```text
*5\r\n$3\r\nSET\r\n$4\r\nname\r\n$3\r\nada\r\n$4\r\nPXAT\r\n$13\r\n1796000000000\r\n
*2\r\n$3\r\nDEL\r\n$4\r\nname\r\n
```

Rendered readably:

```text
SET name ada PXAT 1796000000000
DEL name
```

There is no file header in v1. (A version marker may be added in v2.0.)

## 4. What gets logged

Rule: **log the effect, after it succeeded, in a form that replays identically**.

| Command | Logged as | Condition |
|---|---|---|
| `SET k v` | `SET k v` | The key was actually set (so `NX`/`XX` that did nothing are not logged) |
| `SET k v EX s` / `PX ms` | `SET k v PXAT <abs ms>` | Same |
| `DEL ...` | `DEL ...` | At least one key was deleted |
| `INCR` / `DECR` | same | Succeeded |
| `EXPIRE k s` | `PEXPIREAT k <abs ms>` | Returned 1 |
| `EXPIRE k s` with `s ≤ 0` | `DEL k` | Key existed |
| `PEXPIREAT` | itself (or `DEL k` if the time is in the past) | Returned 1 |
| `PERSIST k` | `PERSIST k` | Returned 1 |
| `FLUSHDB` | `FLUSHDB` | Always |
| Read-only commands | nothing | |
| Failed commands (errors) | nothing | |
| Expiry deletions (lazy or sweep) | nothing | See section 6 |

### Why failed commands are not logged
Replaying a command that failed originally would either fail again (harmless) or, worse, behave differently because state differs. Logging only successes keeps replay faithful.

## 5. Write path

1. The executor runs the command and receives a `CommandResult` containing the AOF records.
2. If the command is a write, the records are non-empty and the server is not replaying: `AofWriter.append(records)` encodes them with `RespWriter.encodeCommand` and writes them to the file channel.
3. Depending on `--fsync`:
   - `always`: call `force(false)` **before** sending the reply, so an acknowledged write is on disk.
   - `everysec`: mark the file dirty; the `AofFlusher` thread calls `force(false)` about once per second.
   - `no`: do nothing; the operating system flushes when it chooses.
4. The reply is sent.

**Order matters:** apply to memory → append to log → (maybe fsync) → reply. Because one thread executes commands, the **order in the log equals the order of execution**, which is what makes replay correct.

### Fsync policies

| Policy | Safety | Speed | Data lost on a crash or power failure |
|---|---|---|---|
| `always` | Highest | Slowest (a disk flush per write) | None that was acknowledged |
| `everysec` *(default)* | Good | Fast | Up to about one second |
| `no` | Lowest | Fastest | Whatever the OS had not yet flushed |

Note the difference between a **process crash** (`kill -9`) and a **machine crash**. After `kill -9`, data already handed to the OS survives even without fsync (the OS still holds it in its cache and writes it later). Fsync matters when the whole machine loses power. The crash test uses `always` to be strict.

## 6. Time and TTLs: the key correctness detail

`EXPIRE k 10` means "10 seconds from **now**". If the log stored it literally and the server restarted an hour later, replay would give the key a fresh 10 seconds, resurrecting data that should be gone.

**Fix:** convert every relative TTL to an **absolute epoch-millisecond deadline** at the moment the command runs. For `SET` with a TTL, log one `SET key value PXAT <deadline>` record so a torn append cannot leave the value without its expiry. `EXPIRE` uses `PEXPIREAT key <deadline>`.

Consequences:

- On replay, a deadline already in the past deletes the key immediately.
- A deadline still in the future is restored with the correct remaining time.
- Expiry deletions themselves need **not** be logged, because the absolute deadlines already encode them. (Redis logs a `DEL`; ReSPect v1 does not, to keep the log smaller. Replay is still correct.)

Assumption: the system clock does not jump backwards between runs. Redis relies on the same assumption.

### Worked example

Commands run at time `T = 1,796,000,000,000 ms`:

| Client command | State change | Logged |
|---|---|---|
| `SET session alice EX 60` | `session` = alice, deadline `T+60,000` | `SET session alice PXAT 1796000060000` |
| `INCR visits` | `visits` = 1 | `INCR visits` |
| `INCR visits` | `visits` = 2 | `INCR visits` |
| `INCR session` (fails: not an integer) | none | nothing |
| `SET temp x NX` (key already exists) | none | nothing |
| `DEL visits` | removed | `DEL visits` |

Resulting file contents (readable form):

```text
SET session alice
PEXPIREAT session 1796000060000
INCR visits
INCR visits
DEL visits
```

If the server is killed and restarted at `T + 30 s`, replay recreates `session` with 30 s left. If restarted at `T + 120 s`, `PEXPIREAT` finds the deadline in the past and deletes `session`, so it is correctly gone.

## 7. Replay on startup

```text
open AOF (create if missing)
parser = new RequestParser()
lastGoodOffset = 0
for each chunk of the file:
    parser.feed(chunk)
    while (args = parser.next()) is a command:
        executor.executeReplay(args)          // replaying = true: nothing is re-logged
        lastGoodOffset = parser.consumedBytes()
at end of file:
    if parser has leftover unconsumed bytes:  // half-written final record
        log WARNING "truncating N bytes"
        truncate file to lastGoodOffset
    else: all good
start accepting clients
```

Rules:

- Replay runs **before** the server accepts connections, on the executor thread, with the `replaying` flag set so commands do not append to the log they are being read from.
- Commands that error during replay are logged as warnings and skipped.
- The file is only truncated when the problem is at the **end** (an incomplete last record).

### Corruption in the middle of the file

If the parser throws `ProtocolException` before the end of the file (garbage bytes in the middle), v1 **refuses to start** with a clear message giving the byte offset. Silently guessing could discard good data after the damage. v1.1 adds an explicit `--aof-repair` option that truncates at the last good offset after confirmation.

## 8. Failure scenarios

| Scenario | Result |
|---|---|
| Clean shutdown | Shutdown hook flushes and closes the file; next start replays everything |
| `kill -9` under `always` | Every acknowledged write is in the file; replay restores it |
| `kill -9` under `everysec` | Up to about one second of writes may be missing; earlier data is intact |
| Machine power loss under `no` | Recent writes may be lost; earlier data is intact |
| Crash mid-write leaves a partial last record | Detected at replay; file truncated to the last complete command |
| Disk full or I/O error while appending | `PersistenceException`: logged as SEVERE and the server **shuts down** so memory and disk cannot silently diverge (v2.0 will switch to read-only mode instead) |
| AOF file deleted | Server starts empty |
| Two servers using the same AOF file | Not supported; use different `--aof-file` paths |
| Garbage in the middle of the file | Refuse to start with the offset (v1); `--aof-repair` (v1.1) |

## 9. Platform notes

- On Windows an open file cannot be deleted or renamed; close the AOF before deleting it in tests.
- `FileChannel.force(false)` flushes data (not necessarily all metadata), which is sufficient for append-only logs.
- Use `StandardOpenOption.CREATE`, `WRITE`, `APPEND` (or position at the end after replay).

## 10. Class responsibilities

| Class | Responsibility |
|---|---|
| `AofWriter` | Open the file, append encoded records, `fsync` on request, close |
| `AofFlusher` | Background thread for `everysec`; wakes once per second, forces if dirty |
| `AofReplayer` | Read the file, feed the parser, execute commands, repair a truncated tail |
| `FsyncPolicy` | Enum: `ALWAYS`, `EVERYSEC`, `NO` |

## 11. Planned improvements

| Version | Improvement |
|---|---|
| v1.1 | `--aof-repair`; log a header with a format version |
| v2.0 | **Compaction**: after replay, write the current state as a fresh minimal AOF to a temporary file, then atomically move it over the old one ("compact on startup"); later a background rewrite. Read-only mode on write failure |
| v3.0 | Replication reuses the same record format |

## 12. Testing

Test cases A-01 to A-14 in `docs/testing.md` cover: round trip, `DEL` replay, absolute TTL rewrite, expired keys not resurrected, no logging of failed commands, truncated tail repair, mid-file corruption, no re-logging during replay, `--no-aof`, `FLUSHDB`, `NX`/`XX` no-ops, and the `kill -9` script.
