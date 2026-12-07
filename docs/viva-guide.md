# ReSPect v1.0 Viva Guide

This guide is a rehearsal aid. Explain the design in your own words and be ready to point to the implementation and tests.

## Short project explanation

ReSPect is a Java 21 key-value server that speaks RESP2 over TCP. It accepts many client connections on virtual threads, but sends every command through one executor thread. That executor owns the in-memory store and AOF write path, keeping mutations ordered and atomic without locks. Expiring keys are checked lazily and removed by a periodic sweep. Successful writes are appended to an AOF and replayed on startup.

## Likely questions

### What problem does the project solve?

It demonstrates how a small in-memory key-value service works: protocol framing, TCP handling, command dispatch, concurrent clients, expiry and recovery from a command log.

### What is RESP2?

RESP2 is a byte-oriented request/reply protocol. Its common markers are `+` for simple strings, `-` for errors, `:` for integers, `$` for bulk strings and `*` for arrays. Commands are arrays of bulk strings; CRLF delimits lines and bulk payloads have explicit byte lengths.

### Why is the parser incremental?

TCP is a stream, not a message transport. A read may contain half a command, one command or several pipelined commands. The parser retains incomplete bytes and consumes only complete requests.

### What makes the protocol handling binary-safe?

Bulk payloads are stored and transmitted as byte arrays with an explicit length. The parser does not treat CRLF or zero bytes inside a bulk payload as terminators.

### Why use a single command executor?

All commands that can mutate data run in one ordered queue. This makes each command atomic with respect to other commands and avoids data races in the store and AOF writer. The trade-off is that one slow operation delays other clients.

### Why use virtual threads for clients?

Socket reads and writes block. A virtual thread per connection keeps the handler code simple while making many mostly-idle clients inexpensive. Virtual threads do not replace the single-threaded state owner.

### How does expiration work?

The store keeps an absolute expiration timestamp for each expiring key. Reads and other key operations lazily remove an expired key; a scheduled sweep also removes keys that nobody accesses. Sweeps run through the command executor so they do not race with commands.

### What does `TTL` return?

`-2` means the key is missing or expired, `-1` means it exists without an expiration, and a non-negative number is the remaining lifetime in seconds.

### What is an AOF?

An append-only file records successful state-changing commands. On startup, ReSPect parses and executes those records to reconstruct the in-memory database.

### What do the fsync policies mean?

`always` forces each successful write before acknowledging it, `everysec` flushes periodically, and `no` lets the operating system choose when to flush. Stronger durability can reduce throughput.

### Why does a TTL write use `PXAT` in the AOF?

An absolute timestamp preserves the original deadline across restarts. Replaying a relative `EX` or `PX` would incorrectly restart the full duration. Storing the value and deadline in one `SET ... PXAT` record also avoids a torn log in which only the value append survives.

### What happens after a crash during an AOF append?

On startup, an incomplete trailing record is truncated to the last complete command. Invalid data in the middle is not silently discarded; startup fails with the offending offset.

### How are commands made testable?

Expiry uses an injectable clock, so tests can advance time without sleeping. Parser and writer tests use byte arrays; server integration tests use loopback sockets and ephemeral ports.

### Why does `--no-aof` exist?

It supports disposable in-memory runs and makes the expected loss-on-restart behavior explicit.

### What is not implemented?

v1.0 is a strings-only RESP2 subset. It does not provide Redis' complete command set, authentication, TLS, replication, transactions, lists/hashes, RESP3 or AOF compaction.

### What security precautions matter?

The server binds to loopback by default and has no authentication or TLS. It should not be exposed to an untrusted network. The protocol also enforces argument, bulk-string and inline-line limits.

## Demo checklist

1. Build and verify with `mvn clean verify`.
2. Start the server and connect using the bundled CLI.
3. Demonstrate `SET`, `GET`, `INCR`, `TTL`, `EXPIRE`, `DEL` and `DBSIZE`.
4. Run `scripts/demo.ps1` on Windows or `scripts/demo.sh` in Bash.
5. Run the forced-crash recovery script and show that the key is restored.
6. Explain one trade-off: the single executor simplifies correctness but limits parallel command execution.

## Slide outline

1. Problem and objectives
2. RESP2 and TCP request flow
3. Package architecture and command lifecycle
4. Concurrency model and expiry
5. AOF durability and crash recovery
6. Tests, limitations and future work
