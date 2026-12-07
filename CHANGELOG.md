# Changelog

## Unreleased

### Added

- Java 21 RESP2 server with an incremental, binary-safe protocol implementation.
- String commands, expiration, serialized command execution and server metrics.
- Append-only persistence with fsync policies, replay, and incomplete-tail repair.
- Bundled CLI with one-shot, interactive and piped-input modes.
- JUnit unit, integration, concurrency and persistence tests.
- Bash and PowerShell demo/crash-recovery scripts, plus user and viva guides.

### Changed

- TTL-bearing `SET` commands are stored as a single `SET ... PXAT` AOF record to preserve expiration across partial appends.
