# ReSPect — Command Reference

Target behaviour for the supported commands. Replies follow Redis RESP2 conventions. Tick the box when a command is implemented **and** tested.

**Versions:** **v1.0** = submission scope · **v1.1** = quick wins · **v2.0** · **v3.0** (see `docs/roadmap.md`).
Command names are case-insensitive. Arity is checked before execution: wrong arity replies `-ERR wrong number of arguments for '<name>' command` (name in lower case).

> Behaviour here is written from knowledge of Redis semantics. **Verify every command against a real Redis** (`redis-cli`) before ticking its box. Unsupported commands reply `-ERR unknown command '<name>', with args beginning with: ...`.

---

## 1. v1.0 command list (18 commands)

| ✓ | Command | Group | Arity | Writes | Notes |
|---|---|---|---|---|---|
| ☐ | `PING [message]` | Connection | 1–2 | no | Core |
| ☐ | `ECHO message` | Connection | 2 | no | Core |
| ☐ | `QUIT` | Connection | 1 | no | Core |
| ☐ | `COMMAND` | Compat | any | no | Support: empty array |
| ☐ | `HELLO` | Compat | any | no | Support: error, forces RESP2 fallback |
| ☐ | `INFO` | Server | 1 | no | Support: basic stats |
| ☐ | `SET key value [EX s \| PX ms \| PXAT epochMs] [NX \| XX]` | Strings | ≥3 | yes | Core |
| ☐ | `GET key` | Strings | 2 | no | Core |
| ☐ | `DEL key [key ...]` | Keys | ≥2 | yes | Core |
| ☐ | `EXISTS key [key ...]` | Keys | ≥2 | no | Core |
| ☐ | `INCR key` | Strings | 2 | yes | Core |
| ☐ | `DECR key` | Strings | 2 | yes | Core |
| ☐ | `EXPIRE key seconds` | Expiry | 3 | yes | Core |
| ☐ | `PEXPIREAT key epochMs` | Expiry | 3 | yes | Used by the AOF |
| ☐ | `TTL key` | Expiry | 2 | no | Core |
| ☐ | `PERSIST key` | Expiry | 2 | yes | Core |
| ☐ | `DBSIZE` | Server | 1 | no | Core |
| ☐ | `FLUSHDB [ASYNC \| SYNC]` | Server | 1–2 | yes | Core; both options behave as sync |

**Core 12:** `PING`, `SET`, `GET`, `DEL`, `EXISTS`, `INCR`, `DECR`, `EXPIRE`, `TTL`, `PERSIST`, `DBSIZE`, `FLUSHDB`. The other six (`ECHO`, `QUIT`, `COMMAND`, `HELLO`, `INFO`, `PEXPIREAT`) exist for client compatibility, diagnostics and persistence.

## 2. Reply cheat sheet

| Reply | Meaning | `redis-cli` (terminal) | Raw / piped output |
|---|---|---|---|
| `+OK` | Simple string | `OK` | `OK` |
| `:n` | Integer | `(integer) n` | `n` |
| `$len ...` | Bulk string | `"text"` | `text` |
| `$-1` | Null bulk | `(nil)` | *(empty line)* |
| `*n ...` | Array | `1) ...` | one element per line |
| `-ERR ...` | Error | `(error) ERR ...` | `ERR ...` |

Common error messages:

| Situation | Error reply |
|---|---|
| Unknown command | `-ERR unknown command 'foo', with args beginning with: ...` |
| Wrong arity | `-ERR wrong number of arguments for 'get' command` |
| Not an integer | `-ERR value is not an integer or out of range` |
| Counter overflow | `-ERR increment or decrement would overflow` |
| Bad option / combination | `-ERR syntax error` |
| Invalid expire value in `SET` | `-ERR invalid expire time in 'set' command` |

## 3. Command details

### PING
`PING` → `+PONG`. `PING message` → bulk string `message`. More than one argument → arity error.
**AOF:** not logged.

### ECHO
`ECHO message` → bulk string `message`.

### QUIT
`+OK`, then the server closes the connection after writing the reply. Pipelined commands after `QUIT` are discarded.

### COMMAND
Returns an empty array `*0`. Exists so `redis-cli` interactive mode does not fail on its start-up probe. Verify with your `redis-cli` version.

### HELLO
Replies with an error beginning `-ERR unknown command`, so clients that try RESP3 fall back to RESP2.

### INFO
Returns a bulk string of `key:value` lines, one per line (`\r\n` separated), with a `# Server` style header:

```text
# Server
respect_version:1.0.0
uptime_in_seconds:42
# Clients
connected_clients:2
# Stats
total_commands_processed:318
# Keyspace
keys:12
# Persistence
aof_enabled:1
aof_fsync_policy:everysec
```

Some client libraries expect Redis-specific keys such as `redis_version`; this is a v1.1 compatibility check.

### SET
`SET key value [EX seconds | PX milliseconds | PXAT epochMs] [NX | XX]`

| Rule | Behaviour |
|---|---|
| Plain `SET` | Stores the value (any previous value, TTL included, is replaced) → `+OK` |
| `EX s` / `PX ms` | Stores the value and sets a TTL; `s`/`ms` must be a positive integer |
| `PXAT epochMs` | Stores the value with an absolute epoch-millisecond deadline; a past deadline expires the key immediately |
| `NX` | Only set if the key does **not** exist; otherwise `(nil)` and nothing changes |
| `XX` | Only set if the key **does** exist; otherwise `(nil)` |
| `NX` with `XX` | `-ERR syntax error` |
| More than one expiry option (`EX`, `PX`, or `PXAT`) | `-ERR syntax error` |
| Missing number after an expiry option | `-ERR syntax error` |
| Non-integer number | `-ERR value is not an integer or out of range` |
| Zero or negative number | `-ERR invalid expire time in 'set' command` |
| Unknown option | `-ERR syntax error` |
| Option names | Case-insensitive |

**AOF:** logged only if the key was actually set. `SET k v EX 10` is logged as one `SET k v PXAT <absolute ms>` record. Keeping the value and deadline in one record prevents a torn AOF append from replaying a permanent value without its TTL.

### GET
Bulk string, or `(nil)` if the key is missing or expired. An empty string value returns an empty bulk string (`""`), **not** nil.

### DEL
`DEL key [key ...]` → integer count of keys actually removed. Also removes their TTL records.
**AOF:** logged if the count is greater than zero.

### EXISTS
`EXISTS key [key ...]` → integer count of existing keys. A key given twice is counted twice.

### INCR / DECR
Adds `+1` / `-1` to the integer stored at the key; a missing key counts as `0`. Returns the new value. The value is stored as its decimal string.

| Rule | Behaviour |
|---|---|
| Value must be a **strict canonical integer** | Optional leading `-`, digits only, no `+`, no leading zeros, no spaces, no decimals, within the signed 64-bit range |
| Not canonical (`abc`, `+5`, `05`, `5.0`, ` 5`) | `-ERR value is not an integer or out of range`; value unchanged |
| Result overflows 64-bit | `-ERR increment or decrement would overflow` |
| TTL | Preserved |

Java's `Long.parseLong` accepts `+5` and `05`, so write a strict parser and test it against real Redis.
**AOF:** logged as the same command (deterministic given the same prior state); not logged on error.

### EXPIRE
`EXPIRE key seconds` → `1` if the timeout was set, `0` if the key does not exist.

| Rule | Behaviour |
|---|---|
| Positive seconds | Sets deadline = now + seconds |
| Zero or negative | Deletes the key and returns `1` (if it existed) |
| Non-integer | `-ERR value is not an integer or out of range` |

**AOF:** logged as `PEXPIREAT key <absolute ms>`; a delete is logged as `DEL key`.

### PEXPIREAT
`PEXPIREAT key epochMs` → `1` or `0` like `EXPIRE`. A timestamp in the past deletes the key. Used mainly when replaying the AOF but available to clients.
**AOF:** logged as itself.

### TTL
Remaining lifetime in seconds, rounded to the nearest second.

| Result | Meaning |
|---|---|
| `-2` | Key does not exist (or has expired) |
| `-1` | Key exists with no expiry |
| `n ≥ 0` | Seconds remaining |

### PERSIST
Removes the TTL. `1` if a TTL was removed, `0` if the key does not exist or had no TTL.
**AOF:** logged if it returned `1`.

### DBSIZE
Number of live keys. ReSPect purges expired keys first, so the count is deterministic (real Redis may still count logically expired keys until they are deleted).

### FLUSHDB
Deletes every key and TTL → `+OK`. Optional `ASYNC`/`SYNC` accepted; both behave synchronously in v1.
**AOF:** logged.

## 4. Command behaviour summary for the AOF

| Command | Logged as | Condition |
|---|---|---|
| `SET k v` | `SET k v` | Key was set |
| `SET k v EX/PX ...` | `SET k v PXAT <abs>` | Key was set |
| `DEL ...` | `DEL ...` | Deleted at least one |
| `INCR` / `DECR` | same command | Succeeded |
| `EXPIRE` (positive) | `PEXPIREAT k <abs>` | Returned 1 |
| `EXPIRE` (≤ 0, key existed) | `DEL k` | Returned 1 |
| `PEXPIREAT` | `PEXPIREAT k <abs>` | Returned 1 (or `DEL k` if in the past and key existed) |
| `PERSIST` | `PERSIST k` | Returned 1 |
| `FLUSHDB` | `FLUSHDB` | Always |
| Read-only commands | not logged | |
| Expiry deletions (lazy or sweep) | not logged | Deadlines are absolute, so replay is correct without it |

Details and reasoning: `docs/persistence.md`.

## 5. Later versions

| Version | Commands |
|---|---|
| **v1.1** | `INCRBY`, `DECRBY`, `APPEND`, `STRLEN`, `MSET`, `MGET`, `PEXPIRE`, `PTTL`, `KEYS pattern`, `TYPE`, `SELECT 0` |
| **v2.0** | Lists: `LPUSH`, `RPUSH`, `LPOP`, `RPOP`, `LRANGE`, `LLEN`. Hashes: `HSET`, `HGET`, `HGETALL`, `HDEL`, `HLEN`, `HEXISTS` |
| **v3.0** | `PUBLISH`, `SUBSCRIBE`, `UNSUBSCRIBE`, `MULTI`, `EXEC`, `DISCARD`, `AUTH`, `SCAN`, `HELLO 3`, `maxmemory` with LRU |

## 6. Known differences from Redis (v1.0)

- Strings only; keys must be valid UTF-8; one database.
- `DBSIZE` purges expired keys before counting.
- `INFO` has ReSPect-specific fields and fewer sections.
- `COMMAND` returns an empty array and `HELLO` always errors.
- No authentication, transactions, scripting, pub/sub or replication.
- Error wording follows Redis for the cases listed here; other messages may differ slightly.

## 7. Per-command verification checklist

1. Unit tests: happy path, missing key, wrong arity, bad arguments.
2. Run the same sequence against real Redis with `redis-cli`; compare replies byte for byte where possible.
3. If it writes state: AOF round-trip test (log → replay → same state).
4. Tick the box here and in the README feature table.
