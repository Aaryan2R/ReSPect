<div align="center">

# Re**SP**ect

**A Redis-compatible in-memory key-value server, written from scratch in Java 21.**
Built on **RESP**, the Redis protocol, and built with respect for the spec.
No frameworks. No runtime dependencies. Works with the real `redis-cli`.

[![CI](https://github.com/Aaryan2R/respect/actions/workflows/ci.yml/badge.svg)](https://github.com/Aaryan2R/respect/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Build](https://img.shields.io/badge/build-Maven-C71A36?logo=apachemaven&logoColor=white)
![Dependencies](https://img.shields.io/badge/runtime%20dependencies-0-brightgreen)
![Version](https://img.shields.io/badge/version-v1.0%20(in%20development)-orange)
![License](https://img.shields.io/badge/license-MIT-blue)

[Quick start](#-quick-start) ·
[Versions](#-versions-and-roadmap) ·
[Commands](docs/commands.md) ·
[Architecture](docs/architecture.md) ·
[Protocol](docs/protocol.md) ·
[Persistence](docs/persistence.md) ·
[Testing](docs/testing.md) ·
[Report](docs/project-report.md)

</div>

> [!NOTE]
> **Status: v1.0 is in development.** This README describes the planned v1.0 design. Features are marked ⬜ planned, 🚧 in progress or ✅ done, and are updated as each stage of the [roadmap](docs/roadmap.md) is finished and tested. Nothing is claimed as working until its box is ticked.

---

## ✨ What is ReSPect?

ReSPect is a small database server that **speaks the Redis wire protocol (RESP)**. Point the official `redis-cli` (or the bundled ReSPect client) at it and you can store, read, count, expire and delete keys, and your data survives a crash thanks to an append-only log.

It is written in plain Java with nothing but the JDK, as a deep dive into how data stores really work: network protocols, concurrency, time-based expiry and crash recovery.

```console
$ java -jar target/respect.jar --cli --port 6380
127.0.0.1:6380> PING
PONG
127.0.0.1:6380> SET session:42 alice EX 30
OK
127.0.0.1:6380> GET session:42
"alice"
127.0.0.1:6380> TTL session:42
(integer) 30
127.0.0.1:6380> INCR visits
(integer) 1
127.0.0.1:6380> EXISTS session:42 visits nope
(integer) 2
127.0.0.1:6380> DEL visits
(integer) 1
127.0.0.1:6380> GET visits
(nil)
127.0.0.1:6380> DBSIZE
(integer) 1
```

<sub>Target session (illustrative). A real demo GIF will replace this once the server runs.</sub>

<!-- A demo GIF can be added when submission screenshots are captured. -->

### What's in a name?

**Re**dis **S**erialization **P**rotocol → **RESP** → Re**SP**ect. The server is built around RESP, so the name highlights the protocol and also reflects the goal: a faithful, careful implementation of a public specification.

## 🎯 Why build this?

Redis sits behind a large share of modern backends as a cache, session store, counter and rate limiter. The best way to understand a system like that is to build one:

- **A real protocol, not a toy one.** If `redis-cli` can talk to it, the parser and replies are right.
- **Real concurrency questions.** Many clients, one consistent store, no lost updates.
- **Real durability questions.** What survives a `kill -9`, and what does it cost?
- **Real time handling.** Keys that expire on their own, and stay correct after a restart.

## 🚀 Features (v1.0)

Status legend: ✅ done · 🚧 in progress · ⬜ planned

| Area | Feature | Status |
|---|---|---|
| **Protocol** | RESP2 request parser (incremental, pipelining-safe, binary-safe) and reply encoder | ✅ |
| | Inline commands, so `nc` / `telnet` work for quick tests | ✅ |
| **Server** | TCP server, one **virtual thread** per client (Java 21) | ✅ |
| | One command-executor thread: every command is atomic, no locks around data | ✅ |
| **Commands** | Strings: `SET` (`EX`/`PX`/`NX`/`XX`), `GET`, `DEL`, `EXISTS`, `INCR`, `DECR` | ✅ |
| | Keys: `EXPIRE`, `PEXPIREAT`, `TTL`, `PERSIST`, `DBSIZE`, `FLUSHDB` | ✅ |
| | Server: `PING`, `ECHO`, `QUIT`, `INFO`, plus `COMMAND` / `HELLO` for client compatibility | ✅ |
| **Expiry** | TTL with lazy expiry on access plus a background sweeper | ✅ |
| **Persistence** | Append-only file (AOF) with `always` / `everysec` / `no` fsync policies | ✅ |
| | Replay on startup; repair of a half-written last record | ✅ |
| **Tooling** | Bundled command-line client (`--cli`), works where `redis-cli` is not installed | ✅ |
| | Demo and crash-test scripts for Bash and PowerShell | ✅ |
| **Quality** | Unit, integration, concurrency and crash-recovery tests, with a written test plan | ✅ |
| **Docs** | Architecture, protocol, commands, persistence, testing, user guide, report and viva guide | ✅ |

## 🗺️ Versions and roadmap

The project is split into versions so that **v1.0 is a complete, submittable project on its own**, and the harder features come later.

| Version | Theme | What it adds | Status |
|---|---|---|---|
| **v1.0** | *Foundation* (college submission) | RESP2, TCP server, string commands, TTL, AOF persistence, bundled CLI, tests, documentation | ⬜ |
| **v1.1** | *Compatibility and polish* | More string commands (`INCRBY`, `MSET`, `MGET`, `APPEND`, ...), `KEYS`, `TYPE`, quoting in inline mode, `redis-benchmark` results, client-library testing | ⬜ |
| **v2.0** | *Data structures and observability* | Lists and hashes, `WRONGTYPE`, min-heap expiry, AOF compaction, Swing dashboard, richer `INFO`, idle timeouts | ⬜ |
| **v3.0** | *Advanced* | Pub/Sub, `MULTI`/`EXEC`, `maxmemory` + LRU eviction, RESP3, `AUTH`, replication | ⬜ |

Full stage-by-stage plan: [`docs/roadmap.md`](docs/roadmap.md).

## ⚡ Quick start

> These steps work once v1.0 is implemented (see the roadmap).

**Requirements:** JDK 21, Maven 3.9+. `redis-cli` is optional because ReSPect ships its own client.

```bash
git clone https://github.com/Aaryan2R/respect.git
cd respect
mvn clean verify                       # compile + run all tests
java -jar target/respect.jar --port 6380
```

In a second terminal:

```bash
java -jar target/respect.jar --cli --port 6380          # interactive client
java -jar target/respect.jar --cli --port 6380 PING     # one-shot command
redis-cli -p 6380 PING                                  # or the real redis-cli
```

Step-by-step setup for Windows, Linux and macOS, plus troubleshooting: [`docs/user-guide.md`](docs/user-guide.md).

**Server flags**

| Flag | Default | Meaning |
|---|---|---|
| `--port` | `6380` | TCP port (real Redis uses 6379, so both can run side by side) |
| `--bind` | `127.0.0.1` | Interface to listen on. Keep localhost: there is no authentication or TLS |
| `--aof-file` | `./data/respect.aof` | Append-only file path |
| `--fsync` | `everysec` | `always`, `everysec` or `no` |
| `--no-aof` | off | Run purely in memory |
| `--max-clients` | `1000` | Reject connections beyond this number |
| `--log-level` | `INFO` | `SEVERE`, `WARNING`, `INFO`, `FINE` |
| `--help`, `--version` | | Print usage or version |

**Client flags (with `--cli`):** `--host` (default `127.0.0.1`), `--port` (default `6380`), optional trailing command for one-shot use. If no command is given it opens an interactive prompt, or reads commands from standard input if piped (`java -jar target/respect.jar --cli < scripts/demo-commands.txt`). Single/double quotes and backslash escapes group arguments containing spaces.

**See it survive a crash**

```bash
scripts/crash-test.sh     # write data, kill -9 the server, restart, verify
scripts/demo.sh           # scripted tour of every supported command
```

On Windows, use `.\scripts\crash-test.ps1` and `.\scripts\demo.ps1`.

## 🧠 How it works

```mermaid
flowchart LR
    C[redis-cli / ReSPect CLI / any RESP2 client] -->|RESP over TCP| A[Acceptor]
    A --> H["Client handlers<br/>one virtual thread each"]
    H -->|parsed commands| Q[(Command queue)]
    Q --> E["Single command-executor thread"]
    E --> S[("In-memory store<br/>strings + expiry times")]
    E --> W[AOF writer] --> F[(append-only file)]
    X[Expiry sweeper] --> Q
    E -->|reply bytes| H
```

1. **Accept.** The server accepts a connection and starts a virtual thread for it.
2. **Parse.** The handler incrementally parses RESP from the socket. Partial reads and pipelined commands are handled.
3. **Execute.** Each command goes on a queue. **One thread** runs commands one at a time, so every command is atomic and the store needs no locks.
4. **Persist.** Successful write commands are appended to the AOF in a replay-safe form (relative TTLs become absolute timestamps).
5. **Reply.** The reply is handed back to the connection's thread and written to the socket.

Deep dives: [`architecture`](docs/architecture.md) · [`protocol`](docs/protocol.md) · [`persistence`](docs/persistence.md).

### Key design decisions

| Decision | Why | Trade-off |
|---|---|---|
| One executor thread | Simple, race-free, same idea as Redis | A slow command delays everyone |
| Virtual threads per connection | Cheap blocking I/O, simple code | Needs Java 21 |
| AOF stores commands as RESP | The same parser replays the log | The log grows until compacted (v2) |
| Relative TTL becomes absolute in the AOF | Replay never "resurrects" expired keys | Slightly more logic when logging |
| Lazy + periodic-scan expiry (v1) | Easy to get right | Scan cost grows with number of TTL keys; v2 uses a min-heap |
| Injectable `Clock` | Expiry tests need no `sleep` | A small extra abstraction |

## 💾 Durability

| `--fsync` | Behaviour | Data you can lose on a crash |
|---|---|---|
| `always` | Force to disk before replying | None that was acknowledged |
| `everysec` *(default)* | Background flush about once per second | Up to about 1 second |
| `no` | Let the OS decide | Whatever the OS had not flushed |

If a crash leaves a half-written last record, ReSPect detects it during replay, truncates the file to the last complete command, and logs a warning.

## 🗂️ Project structure

```text
respect/
├── README.md  LICENSE  CHANGELOG.md  pom.xml
├── docs/        # roadmap, architecture, protocol, commands, persistence,
│                # testing, user guide, project report, viva guide
├── scripts/     # Bash and PowerShell demos and crash tests
├── .github/workflows/ci.yml
└── src/
    ├── main/java/io/github/aaryan2r/respect/
    │   ├── app/          # Main, Config, wiring
    │   ├── protocol/     # RESP parsing and encoding
    │   ├── server/       # acceptor, client handler, command executor
    │   ├── command/      # Command hierarchy and registry
    │   ├── store/        # Value types, store, expiry
    │   ├── persistence/  # AOF writer, replayer, fsync policy
    │   ├── client/       # bundled CLI client
    │   ├── error/        # exception hierarchy
    │   └── util/         # Clock, metrics, helpers
    └── test/java/io/github/aaryan2r/respect/
```

## 🧪 Testing

```bash
mvn clean verify     # unit + integration tests, headless
```

A written test plan with numbered test cases lives in [`docs/testing.md`](docs/testing.md). Highlights: parser tests that feed input **one byte at a time**, expiry tests with a fake clock, AOF replay and truncation tests, a concurrency test (many clients `INCR` one key and the total must be exact), and a real `kill -9` recovery script.

## 🎓 Core Java concepts demonstrated

Built as a Core Java mini-project (first-semester submission).

| Concept | Where |
|---|---|
| OOP, abstraction, inheritance, polymorphism | `Command` hierarchy (one subclass per command), `Value` hierarchy, `RespValue` reply types |
| Interfaces | `Clock`, `RespValue` |
| Overloading | `RespWriter.write(...)`, `Store.set(...)` |
| Exception handling | `RespectException` hierarchy mapped to RESP error replies |
| Packages | Layered package layout above |
| Multithreading | Virtual threads, executor thread, expiry sweeper, AOF flusher |
| File handling | AOF with `FileChannel`, replay, truncation repair |
| Collections and generics | `HashMap`, `ArrayDeque`, `BlockingQueue`, registry maps |
| Modern Java 21 | Virtual threads, records, sealed types, pattern matching |
| JDBC | Not used: the course allows JDBC **or** file handling; ReSPect uses file handling |

## ⚠️ Limitations (v1.0)

- Single node: no replication, clustering, transactions or pub/sub.
- Strings only. Lists and hashes arrive in v2.0.
- RESP2 only, one database, **no authentication, no TLS**. Do not expose it to the internet.
- Keys are UTF-8 text; values are binary-safe.
- The AOF grows until restart compaction arrives in v2.0, and is stored unencrypted.
- Not a full Redis: only the commands in [`docs/commands.md`](docs/commands.md).

## ❓ FAQ

**Is this Redis?** No. It is an independent reimplementation of a public protocol and a small subset of Redis behaviour, in the same spirit as projects like Valkey, KeyDB and Dragonfly (which are far more complete).

**Why Java?** To learn systems programming with the language I study, using modern Java 21 features such as virtual threads.

**Can real Redis clients connect?** The server implements RESP2 for its supported commands. Verify behavior against `redis-cli` with the compatibility checks in [`docs/testing.md`](docs/testing.md); full Redis command and client-library compatibility is out of scope.

**Is it fast?** Not benchmarked yet, and it will not beat Redis. The goal is correctness and clarity first.

**Production ready?** No. It is an educational project.

## 🤝 Contributing

This is a personal learning project, but issues and suggestions are welcome. Please run `mvn clean verify` before opening a pull request.

## 📄 License

[MIT](LICENSE).

*Redis is a registered trademark of Redis Ltd. ReSPect is an independent educational project and is not affiliated with or endorsed by Redis Ltd.*

## 👤 Author

**Aaryan Tibrewal**
[GitHub @Aaryan2R](https://github.com/Aaryan2R) · [LinkedIn](https://www.linkedin.com/in/aaryan-tibrewal) · [Portfolio](https://aaryantibrewal.html-5.me)
