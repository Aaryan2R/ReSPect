package io.github.aaryan2r.respect.command;

import io.github.aaryan2r.respect.store.Store;
import io.github.aaryan2r.respect.util.Clock;
import io.github.aaryan2r.respect.util.ServerMetrics;
import java.util.Objects;

public record CommandContext(
        Store store,
        Clock clock,
        ServerMetrics metrics,
        boolean replaying,
        boolean aofEnabled,
        String fsyncPolicy,
        String version) {

    public CommandContext {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(metrics, "metrics");
        Objects.requireNonNull(fsyncPolicy, "fsyncPolicy");
        Objects.requireNonNull(version, "version");
    }
}
