# ReSPect: A Redis-Compatible In-Memory Key-Value Server in Java

**Core Java Mini Project Report (Semester 1)**

| | |
|---|---|
| **Submitted by** | Aaryan Rajesh Tibrewal |
| **Roll number** | [TO FILL] |
| **Programme / Semester** | [TO FILL] |
| **Institute** | [TO FILL] |
| **Project guide** | [TO FILL] |
| **Academic year** | [TO FILL] |
| **Repository** | https://github.com/Aaryan2R/respect (update if different) |
| **Version covered** | v1.0 |

> **How to use this document.** The implementation and local test outcomes below reflect checks performed in this worktree. Fields marked `[TO FILL]` require personal or institute information that must not be guessed. Add the requested screenshots and personal reflection before submission, and adjust chapter names to match your department's format.

---

## Certificate / Declaration / Acknowledgement

*(Use your institute's templates. A short declaration, for example:)*

> I declare that this project report titled "ReSPect: A Redis-Compatible In-Memory Key-Value Server in Java" is my original work, carried out under the guidance of [TO FILL]. Third-party material (the public Redis protocol specification and Java documentation) is acknowledged in the references.

---

## Abstract

ReSPect is an in-memory key-value database server written in Core Java 21 without runtime libraries. It implements the Redis Serialization Protocol (RESP2) over TCP sockets and includes a bundled command-line client. The server handles concurrent clients using Java virtual threads while executing commands on a single thread, keeping mutations atomic and ordered without locks. Keys can be given a time-to-live and are removed lazily on access or by a background sweeper. Successful writes are appended to an append-only file (AOF); startup replays the file, and an incomplete final record is detected and repaired. The project demonstrates object-oriented design, exception handling, packages, multithreading, collections and file handling. Automated and local process-recovery checks have been run; real-Redis compatibility and remote CI still require separate verification.

**Keywords:** key-value store, in-memory database, RESP protocol, TCP server, Java virtual threads, append-only file, time-to-live, persistence.

---

## Table of contents

1. Introduction
2. Problem statement and objectives
3. Scope and limitations
4. Background and literature survey
5. Feasibility study
6. Requirements
7. System design
8. Implementation
9. Testing
10. Results
11. Conclusion
12. Future scope
13. References
- Appendix A: Command reference summary
- Appendix B: Sample AOF file
- Appendix C: Source code organisation
- Appendix D: Screenshots to include
- Appendix E: User manual summary

---

## 1. Introduction

### 1.1 Background
Applications frequently need to store small pieces of data and read them back very quickly: session information, counters, cached query results and rate-limit state. Disk-based relational databases are comparatively slow for this, so **in-memory key-value stores** are widely used. Redis is the best-known example. It keeps data in RAM, supports expiring keys, and offers optional persistence to disk.

### 1.2 Motivation
Using a database is common; building one teaches how it actually works. Implementing a Redis-compatible server touches networking, protocol design, concurrency, data structures, time handling and file-based persistence, which are exactly the topics a Core Java course covers. Because the real `redis-cli` can talk to the server, correctness can be checked against a real, widely used tool.

### 1.3 Overview of the project
ReSPect consists of: a TCP server; an incremental RESP2 parser and encoder; a command layer built as a class hierarchy; an in-memory store with expiry; an append-only-file persistence engine; and a small command-line client.

---

## 2. Problem statement and objectives

### 2.1 Problem statement
Design and implement, using only Core Java, a lightweight in-memory key-value database server that follows the Redis wire protocol, supports concurrent clients, key expiration and crash-safe persistence, and can be used by standard Redis tools.

### 2.2 Objectives
1. Implement the RESP2 protocol correctly, including partial reads, pipelined commands and binary-safe strings.
2. Provide a core set of commands: `PING`, `SET`, `GET`, `DEL`, `EXISTS`, `INCR`, `DECR`, `EXPIRE`, `TTL`, `PERSIST`, `DBSIZE`, `FLUSHDB` (plus `ECHO`, `QUIT`, `INFO`, `COMMAND`, `HELLO`, `PEXPIREAT`).
3. Support multiple simultaneous clients without data corruption.
4. Implement automatic key expiration.
5. Persist data in an append-only file and recover it after restart or crash.
6. Apply and demonstrate Core Java concepts: OOP, inheritance, overloading, exception handling, packages, multithreading and file handling.
7. Verify the system with a documented test plan.

---

## 3. Scope and limitations

| In scope (v1.0) | Out of scope (planned for later versions) |
|---|---|
| String values only | Lists, hashes, sets (v2.0) |
| 18 commands | Pub/Sub, transactions (v3.0) |
| TTL (lazy + background sweeper) | Min-heap expiry index (v2.0) |
| AOF with three fsync policies | AOF compaction (v2.0) |
| Command-line client | Graphical dashboard (v2.0) |
| Single node | Replication, clustering (v3.0) |
| RESP2 | RESP3 (v3.0) |

**Limitations:** no authentication or TLS (bind to localhost only); keys must be UTF-8 text; one database; the append-only file grows until compaction; performance is not a goal and the server is not intended for production.

---

## 4. Background and literature survey

### 4.1 Key-value stores
A key-value store maps unique keys to values. Operations are simple (`SET`, `GET`, `DEL`) and typically O(1) with a hash table.

### 4.2 Existing systems

| System | Description | Relevance |
|---|---|---|
| Redis | In-memory data structure store; RESP protocol; AOF and snapshot persistence | The system ReSPect is compatible with |
| Memcached | Simple in-memory cache without persistence | Comparison: no TTL persistence or rich types |
| Valkey, KeyDB, Dragonfly | Redis-compatible servers | Show that reimplementing the protocol is an established practice |
| H2 / SQLite | Embedded SQL databases | Different model (relational, on-disk) |

### 4.3 The RESP protocol
RESP encodes data with five types identified by a leading byte: `+` simple string, `-` error, `:` integer, `$` bulk string and `*` array, each terminated by CRLF. Commands are arrays of bulk strings. See `docs/protocol.md`.

### 4.4 Persistence techniques
- **Snapshotting:** periodically dump the entire state; fast to load, may lose recent writes.
- **Append-only log:** record each write; smaller loss window, larger file. ReSPect uses this approach.

### 4.5 Concurrency approaches
- Shared state with locks (risk of races and deadlocks).
- Event loop with a single thread (Redis' model).
- Thread per connection with virtual threads (cheap blocking I/O, Java 21).
ReSPect combines virtual threads for connections with a **single executor thread** for commands.

---

## 5. Feasibility study

| Type | Assessment |
|---|---|
| Technical | Needs only the JDK, Maven and a text editor/IDE. All required APIs (`java.net`, `java.nio`, `java.util.concurrent`, `java.time`) are part of Core Java |
| Operational | Runs on any machine with JDK 21; the bundled CLI means no extra tools are required |
| Economic | Zero cost: open-source tools only |
| Schedule | Planned in eight stages over about five weeks (`docs/roadmap.md`) |
| Risk | Main risks (protocol framing, persistence correctness, scope) are addressed by the staged plan and test plan |

---

## 6. Requirements

### 6.1 Functional requirements

| ID | Requirement |
|---|---|
| FR-1 | The server shall listen on a configurable TCP port and accept multiple clients |
| FR-2 | The server shall parse RESP2 array commands and inline commands |
| FR-3 | The server shall support the commands listed in Appendix A with Redis-compatible replies |
| FR-4 | The server shall support key expiration via `EXPIRE`, `SET ... EX/PX/PXAT` and `PEXPIREAT` |
| FR-5 | The server shall remove expired keys on access and by a background sweeper |
| FR-6 | The server shall append every successful write command to an AOF according to the chosen fsync policy |
| FR-7 | The server shall rebuild its state by replaying the AOF at startup and repair an incomplete final record |
| FR-8 | The server shall reply with RESP errors for invalid commands and close connections that send malformed protocol data |
| FR-9 | A command-line client shall allow interactive, one-shot and scripted use |
| FR-10 | The server shall expose runtime statistics through `INFO` |

### 6.2 Non-functional requirements

| ID | Requirement |
|---|---|
| NFR-1 | **Correctness:** commands are atomic and ordered; replay reproduces the pre-crash state |
| NFR-2 | **Robustness:** malformed input, abrupt disconnects and oversized requests do not crash the server |
| NFR-3 | **Maintainability:** layered packages, one class per command, documented design |
| NFR-4 | **Testability:** time and I/O are abstracted so tests are deterministic |
| NFR-5 | **Portability:** runs on Windows, Linux and macOS with JDK 21 |
| NFR-6 | **Security (basic):** binds to localhost by default; protocol size limits |

### 6.3 Hardware requirements

| Item | Minimum |
|---|---|
| Processor | Any modern dual-core CPU |
| RAM | 4 GB (data is held in memory, so more is better for larger datasets) |
| Disk | A few hundred MB free (AOF growth) |
| Network | Loopback is sufficient |

### 6.4 Software requirements

| Item | Version / note |
|---|---|
| Operating system | Windows 10/11, Linux or macOS |
| JDK | 21 (LTS) |
| Build tool | Maven 3.9+ |
| IDE | IntelliJ IDEA, Eclipse or VS Code |
| Version control | Git and GitHub |
| Testing | JUnit 5 |
| Optional | `redis-cli`, `redis-benchmark`, `nc` |

---

## 7. System design

### 7.1 Architecture

```mermaid
flowchart TB
    subgraph SERVER[server package]
        ACC[Server / Acceptor] --> CH["ClientHandler<br/>(virtual thread per connection)"]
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
    end
    subgraph PERSIST[persistence package]
        AOF[AofWriter]
        RPL[AofReplayer]
    end
    CH --> RP --> EX
    EX --> REG --> C --> ST
    EX --> RW --> CH
    EX --> AOF
    RPL --> EX
```

### 7.2 Modules

| Module | Responsibility |
|---|---|
| Network (`server`) | Accept connections, one handler per client, ordered replies |
| Protocol (`protocol`) | Incremental RESP parsing and encoding |
| Command (`command`) | One class per command; central registry; executor thread |
| Storage (`store`) | In-memory key space with expiry times |
| Persistence (`persistence`) | AOF writing, fsync policy, replay and repair |
| Client (`client`) | Bundled command-line client |
| Error (`error`) | Exception hierarchy mapped to RESP errors |
| Utilities (`util`) | Clock abstraction, metrics |

### 7.3 Use cases

```mermaid
flowchart LR
    U((User / Client app))
    A((Administrator))
    U --> UC1[Store a value]
    U --> UC2[Read a value]
    U --> UC3[Delete / check keys]
    U --> UC4[Count with INCR / DECR]
    U --> UC5[Set / read / remove expiry]
    A --> UC6[Start server with options]
    A --> UC7[Inspect INFO statistics]
    A --> UC8[Restart and recover data from AOF]
```

### 7.4 Data flow

**Level 0 (context)**

```mermaid
flowchart LR
    Client[Client] -->|RESP command| P((ReSPect server))
    P -->|RESP reply| Client
    P -->|append records| D[(AOF file)]
    D -->|replay on start| P
```

**Level 1**

```mermaid
flowchart LR
    Client[Client] -->|bytes| P1((1. Parse RESP))
    P1 -->|command args| P2((2. Execute command))
    P2 <-->|read / write| S[(In-memory store)]
    P2 -->|records| P3((3. Persist to AOF))
    P3 --> D[(AOF file)]
    P2 -->|reply| P4((4. Encode reply))
    P4 -->|bytes| Client
    P5((5. Expiry sweep)) --> S
```

### 7.5 Class diagram

```mermaid
classDiagram
    class Command {
        <<abstract>>
        +name() String
        +arity() int
        +isWrite() boolean
        +execute(ctx, args) CommandResult
    }
    Command <|-- SetCommand
    Command <|-- GetCommand
    Command <|-- DelCommand
    Command <|-- ExistsCommand
    Command <|-- IncrCommand
    Command <|-- ExpireCommand
    Command <|-- TtlCommand
    Command <|-- PersistCommand
    Command <|-- PingCommand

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
        +sweep(nowMs) int
    }
    Store o-- Value

    class CommandExecutor {
        +submit(session, args) Future
    }
    CommandExecutor --> Store
    CommandExecutor --> CommandRegistry
    CommandRegistry o-- Command
    CommandExecutor --> AofWriter

    class RespectException {
        <<exception>>
    }
    RespectException <|-- ProtocolException
    RespectException <|-- CommandException
    RespectException <|-- PersistenceException
```

### 7.6 Sequence diagram (`SET`)

```mermaid
sequenceDiagram
    participant C as Client
    participant H as ClientHandler
    participant P as RequestParser
    participant E as CommandExecutor
    participant S as Store
    participant A as AofWriter
    C->>H: *3 SET k v
    H->>P: feed(bytes)
    P-->>H: [SET, k, v]
    H->>E: submit(args)
    E->>S: set(k, v)
    E->>A: append(SET k v)
    A-->>E: written
    E-->>H: +OK
    H-->>C: +OK
```

### 7.7 Data structures

| Structure | Used for | Why |
|---|---|---|
| `HashMap<String, Value>` | Key space | O(1) lookups; confined to one thread so no concurrent map needed |
| `HashMap<String, Long>` | Absolute expiry deadlines | O(1) lookup and removal |
| `LinkedBlockingQueue<Runnable>` | Command queue | Safe hand-off from many handlers to one executor |
| `byte[]` | Values and protocol data | Binary-safe |
| `LongAdder` | Metrics counters | Cheap concurrent counting |

### 7.8 Persistence format
Commands are stored as RESP arrays (see Appendix B). A TTL-bearing `SET` is recorded as one `SET ... PXAT <absolute-deadline>` command so replay preserves its deadline and a partial append cannot restore the value without its expiry. Details: `docs/persistence.md`.

---

## 8. Implementation

### 8.1 Technology choices

| Choice | Reason |
|---|---|
| Java 21 | LTS release with virtual threads, records and sealed types |
| `ServerSocket` + virtual threads | Simple blocking code that scales to many clients |
| `FileChannel` | Explicit control over `force()` (fsync) |
| Maven | Standard build, dependency management and CI integration |
| JUnit 5 | Standard unit testing framework |

### 8.2 Key algorithms

**Incremental request parsing** (see `docs/protocol.md`): try to parse one command from the current buffer position; if bytes are missing return "need more data" without consuming anything; otherwise advance past the command.

**Command execution:**

```text
loop forever:
    task = queue.take()
    command = registry.lookup(task.name)           // unknown → error reply
    check arity                                    // wrong → error reply
    result = command.execute(context, args)        // may throw CommandException
    if command wrote and not replaying:
        aof.append(result.aofRecords)              // fsync first if policy is ALWAYS
    task.future.complete(encode(result.reply))
```

**Expiry:** every access calls `expireIfNeeded(key, now)`; once per second a sweep task deletes all keys whose deadline has passed.

**Strict integer parsing for `INCR`/`DECR`:** accept only an optional `-`, digits without leading zeros, within 64-bit range; detect overflow with `Math.addExact`.

**AOF replay:** feed the file to the same parser; execute each command with the replaying flag; remember the offset after the last complete command; truncate any incomplete tail.

### 8.3 Core Java concepts applied

| Concept | Where applied |
|---|---|
| Classes and objects | Server, handler, store, parser, writer |
| Abstraction and inheritance | `Command` and `Value` hierarchies; exception hierarchy |
| Polymorphism | `command.execute(...)` called without knowing the concrete command |
| Interfaces | `Clock`, `RespValue` |
| Method overloading | `Store.set(...)`, `RespWriter.write(...)` |
| Exception handling | Custom exceptions mapped to RESP errors; startup validation errors |
| Packages | `app`, `protocol`, `server`, `command`, `store`, `persistence`, `client`, `error`, `util` |
| Multithreading | Virtual threads, executor thread, scheduled sweeper, AOF flusher |
| Synchronization | Thread confinement, blocking queue, futures |
| Collections and generics | `HashMap`, `List<byte[]>`, `BlockingQueue` |
| File handling | `FileChannel`, append, force, replay, truncate |
| Strings and arrays | Byte-level parsing, UTF-8 keys |

### 8.4 Project structure
See Appendix C.

---

## 9. Testing

### 9.1 Strategy
JUnit tests cover the parser, commands, store, expiry, AOF and server integration, including concurrent clients. The Windows PowerShell process-crash recovery script was run locally. Real-Redis comparison and Linux CI have not been performed in this worktree. Full test plan and numbered cases: `docs/testing.md`.

### 9.2 Recorded local results

| Check | Result | Environment / notes |
|---|---|---|
| `mvn clean verify` | Pass: 60 tests, 0 failures, 0 errors | Windows, JDK 21 |
| Packaged CLI one-shot and piped commands | Pass | PING, SET/GET with spaced values, comments and blank lines |
| `scripts/demo.ps1` | Pass | Bundled CLI command tour; temporary server and AOF cleaned up |
| `scripts/crash-test.ps1` | Pass | Forced server-process stop; `acknowledged` value restored after restart |
| Real `redis-cli` comparison | Not run | Do not claim full Redis compatibility |
| Remote Linux CI | Not run | Workflow is configured but has not been observed running |

### 9.3 Automated scenario evidence

| Scenario | Expected | Observed |
|---|---|---|
| 100 clients × 100 `INCR` on one key | Final value `10000` | Verified by `ServerIntegrationTest` |
| Forced process stop with `--fsync always`, then restart | Previously acknowledged value is present | `scripts/crash-test.ps1` printed PASS |
| CLI quoted and piped commands | Values with spaces round-trip; comments and blanks are skipped | Verified against the packaged JAR |

---

## 10. Results

### 10.1 Functional results
The documented v1.0 command set and bundled CLI are implemented. The bundled CLI was exercised locally; reply-by-reply comparison against a real Redis server has not been performed, so no complete compatibility claim is made.

### 10.2 Crash recovery result
The Windows PowerShell recovery script wrote `durable=acknowledged` with `--fsync always`, forcibly stopped the server process, restarted it with the same AOF, and read back `acknowledged`. The script printed PASS and confirmed cleanup. The Bash `kill -9` variant was not run on a native Linux host.

### 10.3 Concurrency result
The automated integration test ran 100 clients with 100 `INCR` operations each against one key and verified the final value was exactly `10000`.

### 10.4 Optional performance observation
No `redis-benchmark` run is recorded; no throughput claim is made.

### 10.5 Screenshots
See Appendix D.

---

## 11. Conclusion

ReSPect shows how an in-memory key-value server can be built with Core Java alone. One command-executor thread keeps mutations atomic and ordered, while virtual threads keep per-connection code simple. Absolute expiry deadlines make persistence correct across restarts, and the incremental parser handles TCP stream framing. The local automated and process-recovery checks provide evidence for the implemented behavior. Add a personal reflection before submitting this report.

## 12. Future scope

| Version | Planned work |
|---|---|
| v1.1 | More string commands, `KEYS`, `TYPE`, quoting, benchmarks, client-library testing, AOF repair option |
| v2.0 | Lists and hashes, min-heap expiry, AOF compaction, Swing dashboard, richer `INFO` |
| v3.0 | Pub/Sub, transactions, memory limits with LRU eviction, RESP3, authentication, replication |

---

## 13. References

*(Check links and add access dates before submitting.)*

1. Redis documentation: "Redis serialization protocol specification" (redis.io).
2. Redis documentation: "Redis persistence" (redis.io).
3. Redis documentation: command reference (redis.io/commands).
4. Oracle: Java SE 21 API documentation (docs.oracle.com/en/java/javase/21/docs/api/).
5. OpenJDK: JEP 444, "Virtual Threads" (openjdk.org/jeps/444).
6. Bloch, J. *Effective Java*, 3rd ed., Addison-Wesley.
7. Goetz, B. et al. *Java Concurrency in Practice*, Addison-Wesley.
8. Kleppmann, M. *Designing Data-Intensive Applications*, O'Reilly.
9. JUnit 5 User Guide (junit.org/junit5).
10. Apache Maven documentation (maven.apache.org).

---

## Appendix A — Command reference summary

| Command | Purpose |
|---|---|
| `PING [msg]` | Check the server is alive |
| `ECHO msg` | Return the message |
| `QUIT` | Close the connection |
| `SET key value [EX s \| PX ms] [NX \| XX]` | Store a value |
| `GET key` | Read a value |
| `DEL key...` | Delete keys |
| `EXISTS key...` | Count existing keys |
| `INCR key` / `DECR key` | Increment / decrement an integer |
| `EXPIRE key seconds` | Set a time-to-live |
| `PEXPIREAT key epochMs` | Set an absolute deadline |
| `TTL key` | Remaining lifetime |
| `PERSIST key` | Remove the TTL |
| `DBSIZE` | Number of keys |
| `FLUSHDB` | Delete everything |
| `INFO` | Server statistics |
| `COMMAND`, `HELLO` | Client compatibility |

Full details: `docs/commands.md`.

## Appendix B — Sample AOF file

```text
SET session alice PXAT 1796000060000
INCR visits
INCR visits
DEL visits
```

(Actual file stores RESP arrays; shown here in readable form.)

## Appendix C — Source code organisation

```text
src/main/java/io/github/aaryan2r/respect/
├── app/          Main, Config
├── protocol/     RespBuffer, RequestParser, ReplyParser, RespWriter, RespValue
├── server/       Server, ClientHandler, CommandExecutor, ClientSession
├── command/      Command, CommandContext, CommandResult, CommandRegistry, *Command
├── store/        Value, StringValue, Store
├── persistence/  AofWriter, AofReplayer, AofFlusher, FsyncPolicy
├── client/       CliClient, ReplyPrinter, CliTokenizer
├── error/        RespectException and subclasses
└── util/         Clock, SystemClock, ServerMetrics
```

## Appendix D — Screenshots to include

- [ ] Server start-up banner
- [ ] `redis-cli` or bundled CLI session: `PING`, `SET`, `GET`, `INCR`
- [ ] TTL demonstration (`SET ... EX 5`, `TTL`, then `GET` returning nil)
- [ ] Error replies (`INCR` on text, unknown command)
- [ ] The AOF file open in an editor
- [ ] `kill -9` and restart showing data recovered
- [ ] `mvn clean verify` output showing all tests passing
- [ ] GitHub Actions run showing green on Linux and Windows
- [ ] `INFO` output

## Appendix E — User manual summary

1. Install JDK 21 and Maven.
2. `mvn clean verify` then `java -jar target/respect.jar --port 6380`.
3. In another terminal: `java -jar target/respect.jar --cli --port 6380`.
4. Run commands; stop the server with Ctrl+C (the AOF is flushed on shutdown).

Full guide: `docs/user-guide.md`.
