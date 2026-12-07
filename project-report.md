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

> **How to use this document.** It is a complete draft of the report. Everything marked `[TO FILL]` or `[RESULT]` depends on your real implementation, screenshots or test runs and **must be completed with real data** before submission. Adjust chapter names and order to match your department's format. Remove this box before submitting.

---

## Certificate / Declaration / Acknowledgement

*(Use your institute's templates. A short declaration, for example:)*

> I declare that this project report titled "ReSPect: A Redis-Compatible In-Memory Key-Value Server in Java" is my original work, carried out under the guidance of [TO FILL]. Third-party material (the public Redis protocol specification and Java documentation) is acknowledged in the references.

---

## Abstract

ReSPect is a Redis-compatible, in-memory key-value database server written entirely in Core Java 21 without external libraries. It implements the Redis Serialization Protocol (RESP2) over TCP sockets, so that the standard `redis-cli` tool and a bundled command-line client can store, retrieve, count, expire and delete data on it. The server handles many concurrent clients using Java virtual threads while executing all commands on a single thread, which keeps every command atomic without locks. Keys can be given a time-to-live and are removed both lazily on access and by a background sweeper. To survive restarts and crashes, every successful write command is appended to an append-only file (AOF); on startup the file is replayed to rebuild the state, and an incomplete final record caused by a crash is detected and repaired. The project demonstrates object-oriented design (inheritance, polymorphism, overloading), exception handling, packages, multithreading, collections and file handling, and is verified by a written test plan with unit, integration, concurrency and crash-recovery tests.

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
| FR-4 | The server shall support key expiration via `EXPIRE`, `SET ... EX/PX` and `PEXPIREAT` |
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
Commands are stored as RESP arrays (see Appendix B). Relative TTLs are converted to absolute `PEXPIREAT` records so replay is correct after downtime. Details: `docs/persistence.md`.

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
Unit tests for parser, commands, store, expiry and AOF; integration tests with a real server on a free port; a concurrency test; a real `kill -9` recovery script; and manual comparison with real Redis. Full test plan and numbered cases: `docs/testing.md`.

### 9.2 Test summary

| Series | Cases | Passed | Failed |
|---|---:|---:|---:|
| Protocol (P) | 20 | [RESULT] | [RESULT] |
| Commands (C) | 42 | [RESULT] | [RESULT] |
| Expiry (E) | 14 | [RESULT] | [RESULT] |
| Persistence (A) | 16 | [RESULT] | [RESULT] |
| Server and concurrency (S) | 12 | [RESULT] | [RESULT] |
| CLI client (L) | 6 | [RESULT] | [RESULT] |
| Robustness (R) | 5 | [RESULT] | [RESULT] |

### 9.3 Sample test cases

| ID | Input | Expected | Actual | Result |
|---|---|---|---|---|
| C-08 | `SET a 1`, `GET a` | `OK`, `1` | [RESULT] | [RESULT] |
| C-27 | `SET n 9223372036854775807`, `INCR n` | overflow error | [RESULT] | [RESULT] |
| E-02 | `SET k v EX 10`, advance 10 s, `GET k` | nil | [RESULT] | [RESULT] |
| A-14 | `kill -9` then restart | all acknowledged data present | [RESULT] | [RESULT] |
| S-03 | 100 clients × 100 `INCR` | `10000` | [RESULT] | [RESULT] |

---

## 10. Results

*(Complete after implementation.)*

### 10.1 Functional results
[RESULT] Describe which commands work and any known differences from Redis.

### 10.2 Crash recovery result
[RESULT] Describe the `kill -9` experiment: data written, how the server was stopped, what was present after restart.

### 10.3 Concurrency result
[RESULT] Describe the multi-client `INCR` test and its outcome.

### 10.4 Optional performance observation
[RESULT] If you ran `redis-benchmark`, report throughput honestly with machine details (`docs/benchmarks.md`). Do not claim to match Redis.

### 10.5 Screenshots
See Appendix D.

---

## 11. Conclusion

ReSPect shows that a useful in-memory key-value server can be built with Core Java alone. Using one command-executor thread removes the need for locks and keeps commands atomic and ordered, while virtual threads keep per-connection code simple. Logging absolute expiry times makes persistence correct across restarts, and the incremental parser handles the realities of TCP streams. The project reinforced object-oriented design, exception handling, multithreading and file handling, and the test plan provides evidence of correctness. [Add one or two sentences about what you personally learned and what was most difficult.]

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
SET session alice
PEXPIREAT session 1796000060000
INCR visits
INCR visits
DEL visits
```

(Actual file stores RESP arrays; shown here in readable form.)

## Appendix C — Source code organisation

```text
src/main/java/io/github/aaryan2r/respect/
├── app/          Main, Config, AppContext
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
