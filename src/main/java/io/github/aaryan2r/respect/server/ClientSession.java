package io.github.aaryan2r.respect.server;

import java.net.SocketAddress;

public record ClientSession(long id, SocketAddress remoteAddress) {
}
