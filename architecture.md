# ReSPect — Architecture (v1.0)

**Runtime:** Java 21, JDK only (zero runtime dependencies) · **Build:** Maven · **Protocol:** RESP2
**Last updated:** 7 December 2026

> This document describes the intended v1.0 design and notes what changes in later versions. Update it whenever the implementation diverges.

---

## 1. Goals and non-goals

**Goals (v1.0)**

1. Speak enough of the Redis protocol that the real `redis-cli` can talk to the server.
2. Be **correct and understandable** first: a simple concurrency model and clear packages.
3. Survive crashes: never corrupt data; lose at most what the fsync policy allows.
4. Be testable without a real clock or a real network wherever possible.
5. Demonstrate Core Java concepts clearly (see `docs/viva-guide.md`).

**Non-goals (v1.0)**

Lists, hashes, sets, transactions, pub/sub, replication, clustering, RESP3, authentication, TLS, multiple databases, memory limits, being faster than Redis. Several of these are planned for v2.0 and v3.0.

## 2. System context

```mermaid
flowchart LR
    U1[Developer using redis-cli] -->|RESP over TCP| S
    U2[ReSPect CLI client] -->|RESP over TCP| S
    U3[Other RESP2 clients] -->|RESP over TCP| S
    subgraph S[ReSPect server process]
        direction TB
        CORE[Network + protocol + commands + store]
    end
    S -->|append commands| F[(AOF file on disk)]
    F -->|replay at startup| S
```

## 3. Component overview

```mermaid
flowchart TB
    subgraph SERVER[server package]
        ACC[Server / Acceptor] --> CH["ClientHandler<br/>(one virtual thread per connection)"]
    end
    subgraph PROTO[protocol package]
        RP[RequestParser]
        RW[RespWriter]
    end
    subgraph CMD[command package]
        EX["CommandExecutor<br/>(single thread, owns all state)"]
        REG[CommandRegistry]
        C[Command subclasses]
    end
    subgraph STORE[store package]
        ST[Store]
        VAL[Value / StringValue]
    end
    subgraph PERSIST[persistence package]
        AOF[AofWriter]
        FL[AofFlusher thread]
        RPL[AofReplayer]
    end
    CH --> RP --> EX
    EX --> REG --> C --> ST
    ST --- VAL
    EX --> RW --> CH
    EX --> AOF --> FL
    RPL --> EX
```

## 4. Packages and classes

Base package: `io.github.aaryan2r.respect`

| Package | Responsibility | Key classes |
|---|---|---|
| `app` | Entry point, flag parsing, wiring | `Main`, `Config`, `AppContext` |
| `protocol` | RESP parsing and encoding | `RespBuffer`, `RequestParser`, `ReplyParser`, `RespWriter`, `RespValue` (+ `SimpleString`, `ErrorReply`, `IntegerReply`, `BulkString`, `ArrayReply`) |
| `server` | Sockets and threads | `Server`, `ClientHandler`, `CommandExecutor`, `ClientSession` |
| `command` | Command objects and dispatch | `Command` (abstract), `CommandContext`, `CommandResult`, `CommandRegistry`, one class per command |
| `store` | Data and expiry | `Value` (abstract), `StringValue`, `Store` |
| `persistence` | Durability | `AofWriter`, `AofReplayer`, `AofFlusher`, `FsyncPolicy` |
| `client` | Bundled CLI | `CliClient`, `ReplyPrinter`, `CliTokenizer` |
| `error` | Exceptions | `RespectException`, `ProtocolException`, `CommandException`, `SyntaxException`, `WrongArityException`, `NotAnIntegerException`, `PersistenceException` |
| `util` | Shared helpers | `Clock`, `SystemClock`, `ServerMetrics`, `Strings` |

**Dependency rules:** `protocol`, `store`, `error` and `util` depend on no other project package (apart from `error`). `command` depends on `store`, `protocol`, `error`. `server` and `persistence` depend on `command`. `client` depends only on `protocol`. `app` wires everything. Commands never touch sockets; the parser never touches the store.

## 5. Class diagram (core)

```mermaid
classDiagram
    class Command {
        <<abstract>>
        +name() String
        +arity() int
        +isWrite() boolean
        +execute(ctx, args) CommandResult
    }
    Command <|-- PingCommand
    Command <|-- EchoCommand
    Command <|-- QuitCommand
    Command <|-- SetCommand
    Command <|-- GetCommand
    Command <|-- DelCommand
    Command <|-- ExistsCommand
    Command <|-- IncrCommand
    Command <|-- ExpireCommand
    Command <|-- PexpireAtCommand
    Command <|-- TtlCommand
    Command <|-- PersistCommand
    Command <|-- DbSizeCommand
    Command <|-- FlushDbCommand
    Command <|-- InfoCommand

    class CommandRegistry {
        +register(Command)
        +lookup(String) Command
    }
    CommandRegistry o-- Command

    class Value {
        <<abstract>>
        +typeName() String
    }
    Value <|-- StringValue

    class Store {
        +get(key) Value
        +set(key, value)
        +set(key, value, expireAtMs)
        +delete(key) boolean
        +expireAt(key) OptionalLong
        +sweep(nowMs) int
    }
    Store o-- Value

    class CommandExecutor {
        +submit(session, args) Future
        -loop()
    }
    CommandExecutor --> CommandRegistry
    CommandExecutor --> Store
    CommandExecutor --> AofWriter

    class RespectException {
        <<exception>>
    }
    RespectException <|-- ProtocolException
    RespectException <|-- CommandException
    RespectException <|-- PersistenceException
    CommandException <|-- SyntaxException
    CommandException <|-- WrongArityException
    CommandException <|-- NotAnIntegerException
```

`IncrCommand` is instantiated twice, with deltas `+1` (for `INCR`) and `-1` (for `DECR`).

## 6. Threading model

| Thread | Count | Job |
|---|---|---|
| Acceptor | 1 | `ServerSocket.accept()`; starts a handler per connection |
| Client handler | 1 virtual thread per connection | Read bytes, parse commands, submit to the executor, wait for the reply, write it |
| Command executor | **1 platform thread** | Runs *every* command; the only thread that touches the store and the AOF buffer |
| Expiry sweeper | 1 scheduled task | About once per second, enqueues a sweep task onto the executor queue |
| AOF flusher | 1 | For `everysec`, calls `force()` about once per second when there is unflushed data |

**Rules**

- **Thread confinement:** the store and the AOF write path are touched only by the executor thread. No locks are needed and every command is atomic and ordered.
- Sweeps are submitted as tasks on the same queue, so they never race with commands.
- Avoid `synchronized` around blocking calls in virtual-thread code (in Java 21 it can pin the carrier thread). Use `ReentrantLock` if a lock is ever needed.
- Metrics use `LongAdder`/atomics so any thread can read them.
- Backpressure is natural: each handler waits for its reply before sending the next command, so the queue never holds more tasks than there are connected clients.
- If virtual threads cause trouble, swap the handler executor for `Executors.newCachedThreadPool()`; nothing else changes.

**Trade-off:** one slow command blocks all others (head-of-line blocking). In v1 all commands are O(1) except `FLUSHDB` and the sweep, so this is acceptable. Redis makes the same trade-off.

## 7. Request lifecycle

```mermaid
sequenceDiagram
    participant C as Client
    participant H as ClientHandler
    participant P as RequestParser
    participant E as CommandExecutor
    participant S as Store
    participant A as AofWriter
    C->>H: bytes (*3 SET k v)
    H->>P: feed(bytes)
    P-->>H: [SET, k, v]
    H->>E: submit(session, args)
    E->>E: lookup command, check arity
    E->>S: set(k, v)
    E->>A: append(SET k v)
    A-->>E: written (fsync per policy)
    E-->>H: reply bytes (+OK)
    H-->>C: +OK
```

1. The client sends a command encoded as a RESP array of bulk strings (or an inline line).
2. The handler appends the bytes to its parse buffer and extracts every **complete** command (zero, one or many).
3. Each command is submitted to the executor as a task holding the session, the arguments and a `CompletableFuture<byte[]>`.
4. The executor looks up the command, checks arity, executes it. A command returns a `CommandResult`: the reply, the AOF records to log, and whether to close the connection.
5. If the command changed state, the executor appends its replay-safe records to the AOF (and forces to disk first if the policy is `always`).
6. The reply bytes complete the future; the handler (a cheap, blocked virtual thread) writes them. Replies for one batch are flushed together.
7. The handler parses the next command. Replies therefore stay in order, even when pipelined.

## 8. Data model

```java
abstract class Value { abstract String typeName(); }          // "string"
final class StringValue extends Value { final byte[] bytes; }

final class Store {
    private final HashMap<String, Value> data = new HashMap<>();
    private final HashMap<String, Long> expiresAt = new HashMap<>();   // absolute epoch ms
}
```

- **Keys** are UTF-8 `String`s (documented limitation). **Values** are binary-safe `byte[]`.
- `Value` is an abstract class with one subclass in v1 so that v2.0 can add `ListValue` and `HashValue` without touching the commands or the AOF.
- Every access first calls `expireIfNeeded(key, nowMs)` (lazy expiry).
- Overloading: `Store.set(key, value)` and `Store.set(key, value, expireAtMs)`; `RespWriter.write(String)`, `write(long)`, `write(byte[])`, `write(List<byte[]>)`.

### Commands

```java
abstract class Command {
    abstract String name();
    abstract int arity();                   // exact count, or -N meaning "at least N"
    boolean isWrite() { return false; }
    abstract CommandResult execute(CommandContext ctx, List<byte[]> args);
}
record CommandResult(RespValue reply, List<List<byte[]>> aofRecords, boolean closeConnection) {}
```

`CommandContext` gives a command the store, the clock, the metrics and the `replaying` flag. `CommandRegistry` maps an upper-cased name to a `Command` instance. Arity is checked centrally before `execute`.

## 9. Expiry (v1.0)

- **Lazy:** every access checks the key's deadline and deletes the key if it has passed.
- **Active (sweeper):** about once per second, a sweep task walks the `expiresAt` map and deletes keys whose deadline has passed. It runs on the executor thread, so it never races with commands.
- **Time source:** a `Clock` interface (`SystemClock` in production, `FakeClock` in tests). All deadlines are absolute epoch milliseconds.
- `TTL` returns `-2` if the key does not exist, `-1` if it has no expiry, otherwise the remaining time in seconds (rounded to the nearest second, as Redis does).
- **Known limitation:** the sweep is O(number of keys with a TTL). v2.0 replaces it with a min-heap ordered by deadline.

## 10. Error model

```text
RespectException (RuntimeException)
├── ProtocolException        malformed RESP; reply -ERR Protocol error and close
├── CommandException         reply -ERR ...
│   ├── SyntaxException      -ERR syntax error
│   ├── WrongArityException  -ERR wrong number of arguments for 'xxx' command
│   └── NotAnIntegerException -ERR value is not an integer or out of range
└── PersistenceException     AOF I/O or corruption problems
```

- The executor catches `CommandException` in one place and writes the RESP error; a bad command never kills the server.
- Unexpected exceptions are logged and returned as `-ERR internal error`.
- `ProtocolException` is handled by the client handler: send the error, close the connection.
- `PersistenceException` while appending is **fatal** in v1 (see `docs/persistence.md`).

## 11. Configuration

Flags: `--port`, `--bind`, `--aof-file`, `--fsync`, `--no-aof`, `--max-clients`, `--log-level`, `--help`, `--version`, plus `--cli` (client mode) with `--host`. Parsed once in `Config`; invalid values fail fast with a clear message and a non-zero exit status. Defaults are listed in the README.

## 12. Bundled CLI client

`java -jar respect.jar --cli [--host h] [--port p] [command args...]`

| Mode | When | Behaviour |
|---|---|---|
| One-shot | A command is given as arguments | Send it, print the reply, exit |
| Interactive | No command, terminal attached | Prompt `host:port>`, read lines, pretty output (`(integer) 1`, `"text"`, `(nil)`) |
| Piped | No command, stdin redirected | Read lines until end of input, no prompt, raw output (same as `redis-cli` when output is redirected) |

Comment lines starting with `#` and blank lines are ignored. Double quotes group words with spaces. The client reuses `RespWriter.encodeCommand` and `ReplyParser`.

## 13. Security stance (v1.0)

- Binds to `127.0.0.1` by default. No authentication and no TLS: do not expose it to a network.
- Protocol limits against hostile input: at most 1,024 arguments, 16 MiB per bulk string, 64 KiB per inline line; a connection cap (`--max-clients`).
- No code execution paths: commands come from a fixed registry.
- The AOF is plain text with default file permissions.
- Logs never contain values; keys are logged only at `FINE` level.

## 14. Observability

- `INFO` returns `key:value` lines: `respect_version`, `uptime_in_seconds`, `connected_clients`, `total_commands_processed`, `keys`, `aof_enabled`.
- `ServerMetrics` is the single source for `INFO`.
- Logging: `java.util.logging` to the console; start-up banner shows port, AOF path, fsync policy.

## 15. Design decisions and alternatives

| Decision | Alternatives considered | Why this |
|---|---|---|
| Single executor thread | `ConcurrentHashMap` + locks; sharded executors | A concurrent map does not make multi-step commands atomic (`INCR`, `DEL a b`, `FLUSHDB`, value + TTL together), and AOF order would need extra locking. One thread gives atomicity and ordering for free |
| Virtual threads per connection | NIO selector loop; platform thread pool | Much simpler code with the same behaviour; modern Java 21 |
| AOF of RESP commands | Binary snapshot (RDB style) | Reuses the parser; human-readable; easy to test |
| Absolute TTLs in the log | Log as received | Replay after downtime would otherwise extend every TTL |
| Periodic-scan expiry (v1) | Min-heap; random sampling | Least code and least risk for v1; upgrade path is clear |
| `String` keys | `byte[]` wrapper keys | Simpler; documented limitation |
| Abstract `Value` with one subclass | Plain `byte[]` in the map | Pays off in v2 with no changes to commands or AOF |
| Fatal on AOF write failure | Continue in memory; read-only mode | Prevents memory and disk silently diverging. Read-only mode is a v2 improvement |
| No dependencies | Netty, Jackson, etc. | Core Java focus; nothing to audit |

## 16. What changes in later versions

| Version | Architectural change |
|---|---|
| v1.1 | More `Command` subclasses; inline parser learns quotes; `--aof-repair` |
| v2.0 | `ListValue`/`HashValue` subclasses and `WRONGTYPE` checks; `ExpiryIndex` min-heap replaces the scan; AOF compaction; `dashboard` package (Swing) reading `ServerMetrics` |
| v3.0 | Pub/Sub registry owned by the executor; transaction queue per session; memory accounting for LRU; RESP3 writer; replication stream built on the AOF format |

## 17. Known limitations (v1.0)

- Head-of-line blocking from slow commands.
- Keys are UTF-8 only; one database.
- Sweep cost grows with the number of TTL keys.
- The AOF grows without bound until compaction (v2.0).
- Memory is bounded only by the JVM heap.
- AOF write failure stops the server.
