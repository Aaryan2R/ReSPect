# ReSPect — The RESP2 Protocol

**RESP** = **RE**dis **S**erialization **P**rotocol. It is how a client and a Redis-compatible server exchange commands and replies over a TCP connection. ReSPect implements **RESP2**, the classic version supported by every Redis client.

**Last updated:** 7 December 2026
Official specification: the "Redis serialization protocol specification" page on redis.io (verify the current URL before citing it).

---

## 1. Why a protocol at all?

TCP gives you a **stream of bytes** with no message boundaries. Client and server must agree on how to tell where one command ends and the next begins, and how to represent strings, numbers, errors and lists. RESP is that agreement. It is deliberately simple:

- **Text-based framing** you can read in a terminal and test with `nc`.
- **Length-prefixed strings**, so values can contain any bytes.
- **Five data types**, each identified by its first byte.

If ReSPect speaks RESP correctly, real clients cannot tell it from Redis for the commands it supports.

## 2. The five types

Every element starts with a one-character prefix and ends with `\r\n` (CRLF: bytes `0x0D 0x0A`).

| Prefix | Type | Wire format | Example | Used for |
|---|---|---|---|---|
| `+` | Simple string | `+<text>\r\n` | `+OK\r\n` | Short status replies (`OK`, `PONG`) |
| `-` | Error | `-<message>\r\n` | `-ERR unknown command\r\n` | Error replies |
| `:` | Integer | `:<number>\r\n` | `:42\r\n` | Counts, `INCR` results, `TTL` |
| `$` | Bulk string | `$<length>\r\n<bytes>\r\n` | `$3\r\nada\r\n` | Binary-safe strings |
| `*` | Array | `*<count>\r\n<elements...>` | `*2\r\n$3\r\nfoo\r\n$3\r\nbar\r\n` | Commands; lists of replies |

**Null values**

| Meaning | Encoding | `redis-cli` shows |
|---|---|---|
| Null bulk string (missing key) | `$-1\r\n` | `(nil)` |
| Null array | `*-1\r\n` | `(nil)` |
| Empty bulk string | `$0\r\n\r\n` | `""` |
| Empty array | `*0\r\n` | `(empty array)` |

Notes:

- Simple strings and errors **cannot contain `\r` or `\n`**. Use a bulk string for arbitrary data.
- A bulk string's length counts **bytes**, not characters. `héllo` in UTF-8 is 6 bytes: `$6\r\nh\xc3\xa9llo\r\n`.
- Error messages conventionally start with an uppercase code word (`ERR`, `WRONGTYPE`).

## 3. Requests: how commands are sent

A client sends each command as an **array of bulk strings**, where the first element is the command name.

`SET name ada` becomes:

```text
*3\r\n
$3\r\nSET\r\n
$4\r\nname\r\n
$3\r\nada\r\n
```

On the wire it is one continuous byte sequence: `*3\r\n$3\r\nSET\r\n$4\r\nname\r\n$3\r\nada\r\n`.

### Inline commands

For convenience (`telnet`, `nc`), a server also accepts a **plain text line**:

```text
SET name ada\r\n
```

A line is split on whitespace into arguments. ReSPect v1 supports whitespace splitting only; quoting arrives in v1.1. The bundled CLI uses the array form, so it supports quotes on the client side.

How the parser tells them apart: if the first byte of a command is `*`, it is the array form; otherwise it is an inline line.

## 4. Replies

| Command | Typical reply bytes | Meaning |
|---|---|---|
| `PING` | `+PONG\r\n` | Simple string |
| `SET a 1` | `+OK\r\n` | Simple string |
| `GET a` | `$1\r\n1\r\n` | Bulk string |
| `GET missing` | `$-1\r\n` | Null bulk |
| `DEL a b` | `:2\r\n` | Integer |
| `TTL a` | `:-1\r\n` | Integer (negative values are allowed) |
| `INCR text` | `-ERR value is not an integer or out of range\r\n` | Error |
| `COMMAND` | `*0\r\n` | Empty array |

## 5. Worked examples

| What you type | Bytes sent (shown with `\r\n` as `⏎`) | Reply bytes | You see |
|---|---|---|---|
| `PING` | `*1⏎$4⏎PING⏎` | `+PONG⏎` | `PONG` |
| `ECHO hi` | `*2⏎$4⏎ECHO⏎$2⏎hi⏎` | `$2⏎hi⏎` | `"hi"` |
| `SET k v EX 5` | `*5⏎$3⏎SET⏎$1⏎k⏎$1⏎v⏎$2⏎EX⏎$1⏎5⏎` | `+OK⏎` | `OK` |
| `GET nokey` | `*2⏎$3⏎GET⏎$5⏎nokey⏎` | `$-1⏎` | `(nil)` |
| `EXISTS a b` | `*3⏎$6⏎EXISTS⏎$1⏎a⏎$1⏎b⏎` | `:1⏎` | `(integer) 1` |

You can try it with `nc`:

```bash
printf 'PING\r\n' | nc localhost 6380                       # inline, replies +PONG
printf '*1\r\n$4\r\nPING\r\n' | nc localhost 6380           # array form, replies +PONG
printf 'PING\r\nPING\r\n' | nc localhost 6380               # pipelined, two replies
```

## 6. Pipelining

A client may send many commands without waiting for replies. The server must read them all and answer **in the same order**. Consequences for the parser:

- One `read()` from the socket can contain **several complete commands**.
- One `read()` can end in the **middle** of a command.
- The parser must handle both without losing or duplicating bytes.

ReSPect processes commands from one connection sequentially and flushes the batch of replies at once.

## 7. The parser

### Design

The server-side `RequestParser` is **incremental**:

- It owns a growable byte buffer (`RespBuffer`) with a read position.
- `next()` tries to parse one command starting at the read position.
- If the bytes are **incomplete**, it returns "need more data" and leaves the read position **unchanged**.
- If a complete command is found, it advances the read position past it and returns the arguments.
- The caller appends new bytes whenever they arrive and calls `next()` in a loop until it reports "need more data".

Because the read position only moves on success, no partial state needs to be saved: the parser simply tries again from the same place when more bytes arrive.

### Pseudo-code

```text
next():
    if buffer has no unread bytes: return NEED_MORE
    start = readPos
    if buffer[start] == '*':
        line = readLine()                       // up to CRLF, or NEED_MORE
        if line missing: return NEED_MORE
        n = parseInteger(line after '*')        // ProtocolException if invalid
        if n <= 0:                              // *0 and *-1: ignore silently
            readPos = after line; return EMPTY
        if n > MAX_ARGS: throw ProtocolException("invalid multibulk length")
        args = []
        repeat n times:
            line = readLine()
            if line missing: readPos = start; return NEED_MORE
            if line[0] != '$': throw ProtocolException("expected '$', got '<c>'")
            len = parseInteger(line after '$')  // ProtocolException if invalid
            if len < 0 or len > MAX_BULK: throw ProtocolException("invalid bulk length")
            if fewer than len + 2 bytes available: readPos = start; return NEED_MORE
            payload = next len bytes
            if next 2 bytes != CRLF: throw ProtocolException(...)
            args.add(payload); advance past payload and CRLF
        return args
    else:
        line = readLine() with MAX_INLINE limit
        if line missing:
            if unread bytes > MAX_INLINE: throw ProtocolException("too big inline request")
            return NEED_MORE
        return split line on whitespace        // empty line → EMPTY
```

On `NEED_MORE`, the position is reset to `start`, so nothing has been consumed.

### Edge cases

| Input | Expected behaviour |
|---|---|
| `*1\r\n$4\r\nPING\r\n` split into single bytes | No command until the last byte arrives, then exactly one |
| Two commands in one buffer | Two commands returned in order |
| Bulk payload containing `\r\n` | Preserved exactly; length decides, not content |
| `$0\r\n\r\n` | Empty-string argument |
| `*0\r\n` or `*-1\r\n` | Ignored; no reply |
| `*abc\r\n` | `-ERR Protocol error: invalid multibulk length`, close |
| `*1\r\n$abc\r\n` | `-ERR Protocol error: invalid bulk length`, close |
| `$-5` as a request bulk length | `invalid bulk length` |
| Bulk length above the limit | `invalid bulk length` |
| `*1\r\n:5\r\n` | `-ERR Protocol error: expected '$', got ':'` |
| Missing CRLF after payload | Protocol error, close |
| Inline line longer than limit with no newline | `-ERR Protocol error: too big inline request`, close |
| Lone `\n` line ending in inline mode | Accept (many tools send LF only); strip an optional preceding `\r` |
| Invalid UTF-8 in a *key* | Key handling is UTF-8; replacement characters are a documented limitation |

### Limits (defensive)

| Limit | v1 value | Purpose |
|---|---|---|
| Max arguments per command | 1,024 | Stop memory exhaustion by huge arrays |
| Max bulk string length | 16 MiB | Same |
| Max inline line length | 64 KiB | Stop endless lines |

Violations raise `ProtocolException`; the handler replies `-ERR Protocol error: ...` and closes the connection, because the stream can no longer be trusted to be in sync.

## 8. The writer

`RespWriter` encodes replies and commands to bytes. Overloaded methods:

| Method | Produces |
|---|---|
| `write(String simple)` | `+...\r\n` (via a dedicated `simple` helper) |
| `writeError(String message)` | `-...\r\n` |
| `write(long n)` | `:n\r\n` |
| `write(byte[] bulk)` | `$len\r\n...\r\n`, or `$-1\r\n` for `null` |
| `write(List<byte[]> items)` | `*n\r\n` followed by each bulk |
| `encodeCommand(List<byte[]> args)` | A request array (used by the AOF and the CLI client) |

Because the AOF stores commands in exactly this format, the parser that reads client input also replays the log.

## 9. The client-side reply parser

`ReplyParser` is the mirror image, used by the bundled CLI and by tests. It reads `+`, `-`, `:`, `$`, `*` and returns a `RespValue`. Arrays can contain arrays, so it is recursive. It is incremental in the same way as the request parser.

## 10. Handshake behaviour of real clients

- `redis-cli` in **interactive mode** may send extra commands on connect (for example `COMMAND DOCS`) to build hints. ReSPect replies with an empty array.
- Newer clients may try `HELLO 3` to switch to RESP3. ReSPect replies with an error beginning `-ERR unknown command`, which makes clients fall back to RESP2.
- Some libraries send `CLIENT SETINFO ...` or `SELECT 0` on connect. v1 returns an unknown-command error for `CLIENT`; most libraries tolerate it. This is tested in v1.1 with real client libraries.

Behaviour differs between client versions, so always observe what your `redis-cli` actually sends (for example with `nc -l` or by logging commands at `FINE` level).

## 11. RESP3 (not in v1)

RESP3 adds maps, sets, booleans, doubles, null as a type and push messages, and is enabled with `HELLO 3`. It is on the v3.0 list.

## 12. Glossary

| Term | Meaning |
|---|---|
| CRLF | The two bytes `\r\n` that end every RESP element |
| Bulk string | Length-prefixed, binary-safe string |
| Pipelining | Sending several commands without waiting for replies |
| Inline command | A plain text command line instead of a RESP array |
| Framing | Deciding where one message ends in a byte stream |
| Binary-safe | Able to carry any byte values, including `\0` and `\r\n` |
