package io.github.aaryan2r.respect.util;

import java.util.concurrent.atomic.LongAdder;

public final class ServerMetrics {
    private final long startedAtMillis;
    private final LongAdder connectedClients = new LongAdder();
    private final LongAdder totalCommandsProcessed = new LongAdder();

    public ServerMetrics(Clock clock) {
        startedAtMillis = clock.millis();
    }

    public void clientConnected() {
        connectedClients.increment();
    }

    public void clientDisconnected() {
        connectedClients.decrement();
    }

    public long connectedClients() {
        return connectedClients.sum();
    }

    public void commandProcessed() {
        totalCommandsProcessed.increment();
    }

    public long totalCommandsProcessed() {
        return totalCommandsProcessed.sum();
    }

    public long uptimeSeconds(long nowMillis) {
        return Math.max(0, (nowMillis - startedAtMillis) / 1000);
    }
}
