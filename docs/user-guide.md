# ReSPect v1.0 User Guide

ReSPect is a Java 21 RESP2 key-value server. It stores string values in memory and can replay successful writes from an append-only file (AOF). The bundled CLI is included in the executable JAR; no Redis installation is required.

## Requirements and build

- JDK 21
- Maven 3.9 or newer
- Optional: `redis-cli` for compatibility checks

From the repository root:

```shell
mvn clean verify
```

The runnable artifact is `target/respect.jar`.

## Start the server

```shell
java -jar target/respect.jar --port 6380
```

By default the server binds to `127.0.0.1`, writes to `data/respect.aof`, and uses the `everysec` fsync policy. Keep the default bind address unless you have deliberately configured a trusted network: v1.0 does not provide authentication or TLS.

| Option | Default | Description |
|---|---:|---|
| `--port` | `6380` | TCP port; `0` asks the OS to select a free port |
| `--bind` | `127.0.0.1` | Local address to bind |
| `--aof-file` | `data/respect.aof` | AOF path |
| `--fsync` | `everysec` | `always`, `everysec` or `no` |
| `--no-aof` | off | Disable persistence |
| `--max-clients` | `1000` | Maximum simultaneous clients |
| `--log-level` | `INFO` | `SEVERE`, `WARNING`, `INFO` or `FINE` |
| `--help` | | Print usage |
| `--version` | | Print version |

Stop the server with Ctrl+C. A graceful stop closes the AOF. With `--fsync always`, each successful write is forced before its reply is sent; other policies trade durability for throughput.

## Connect with the bundled client

Open an interactive prompt in a second terminal:

```shell
java -jar target/respect.jar --cli --host 127.0.0.1 --port 6380
```

Run a single command:

```shell
java -jar target/respect.jar --cli --port 6380 SET greeting "hello world"
java -jar target/respect.jar --cli --port 6380 GET greeting
```

The interactive and piped command tokenizer supports single or double quotes and backslash escapes. When standard input or output is redirected, replies are printed in raw form; in a terminal, integers, nulls and arrays receive readable labels.

Run a command file (blank lines and lines beginning with `#` are ignored):

```shell
java -jar target/respect.jar --cli --port 6380 < scripts/demo-commands.txt
```

The CLI returns a non-zero exit status for a connection failure, a server error reply or malformed input. It prints connection failures to standard error.

## Use `redis-cli` (optional)

If installed, the real Redis CLI can connect to the same server:

```shell
redis-cli -h 127.0.0.1 -p 6380 PING
redis-cli -h 127.0.0.1 -p 6380 SET greeting "hello world"
redis-cli -h 127.0.0.1 -p 6380 GET greeting
```

v1.0 implements a limited command set, not the full Redis server API. See [`commands.md`](commands.md) for supported operations and known differences.

## Persistence and crash recovery

The AOF stores replayable RESP commands. Relative TTLs are recorded using an absolute `PXAT` deadline so a restart cannot extend a key's lifetime. An incomplete final record is truncated during replay; corruption in the middle of the file stops startup with an error.

Run a forced-crash recovery check:

```shell
bash scripts/crash-test.sh
```

On Windows PowerShell:

```powershell
.\scripts\crash-test.ps1
```

These scripts create temporary data, write a key with `--fsync always`, forcibly stop the server process, restart it, verify the key, then clean up their temporary files.

## Run the demo

Linux/macOS or a compatible Bash environment:

```shell
bash scripts/demo.sh
RESPECT_DEMO_CLIENT=redis-cli bash scripts/demo.sh
```

Windows PowerShell:

```powershell
.\scripts\demo.ps1
.\scripts\demo.ps1 -Client redis-cli
```

The demo chooses a temporary port, runs the v1.0 command tour, and removes its temporary AOF and server process afterward. The Bash script accepts `RESPECT_DEMO_PORT` to choose a specific port; its client defaults to the bundled CLI.

## Troubleshooting

- **Connection refused:** start the server first, then confirm the host and port in the client command.
- **Port already in use:** choose another port with `--port`.
- **AOF startup error:** check that the AOF path is readable and writable. Do not remove a corrupt file unless its data can be discarded or backed up.
- **`unknown command`:** only the v1.0 commands in `commands.md` are implemented; later-version commands are intentionally out of scope.
- **Java version error:** run `java -version` and select a JDK 21 installation.

## v1.0 limitations

ReSPect stores strings in one in-memory database. It does not implement authentication, TLS, replication, transactions, data structures, AOF compaction or the complete Redis API. It is an educational project, not a production Redis replacement.
