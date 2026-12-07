package io.github.aaryan2r.respect.store;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;

public final class Store {
    private final Map<String, Value> data = new HashMap<>();
    private final Map<String, Long> expiresAt = new HashMap<>();

    public Value get(String key, long nowMillis) {
        expireIfNeeded(key, nowMillis);
        return data.get(key);
    }

    public void set(String key, Value value) {
        data.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
        expiresAt.remove(key);
    }

    public void set(String key, Value value, long expireAtMillis) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        data.put(key, value);
        expiresAt.put(key, expireAtMillis);
    }

    public void setPreservingExpiry(String key, Value value, long nowMillis) {
        expireIfNeeded(key, nowMillis);
        data.put(key, Objects.requireNonNull(value, "value"));
    }

    public boolean delete(String key, long nowMillis) {
        expireIfNeeded(key, nowMillis);
        expiresAt.remove(key);
        return data.remove(key) != null;
    }

    public OptionalLong expireAt(String key, long nowMillis) {
        if (get(key, nowMillis) == null) {
            return OptionalLong.empty();
        }
        Long deadline = expiresAt.get(key);
        return deadline == null ? OptionalLong.empty() : OptionalLong.of(deadline);
    }

    public boolean setExpireAt(String key, long expireAtMillis, long nowMillis) {
        if (get(key, nowMillis) == null) {
            return false;
        }
        if (expireAtMillis <= nowMillis) {
            delete(key, nowMillis);
        } else {
            expiresAt.put(key, expireAtMillis);
        }
        return true;
    }

    public boolean persist(String key, long nowMillis) {
        if (get(key, nowMillis) == null) {
            return false;
        }
        return expiresAt.remove(key) != null;
    }

    public long ttlSeconds(String key, long nowMillis) {
        if (get(key, nowMillis) == null) {
            return -2;
        }
        Long deadline = expiresAt.get(key);
        if (deadline == null) {
            return -1;
        }
        long remaining = deadline - nowMillis;
        return Math.round(remaining / 1000.0);
    }

    public int sweep(long nowMillis) {
        int removed = 0;
        Iterator<Map.Entry<String, Long>> iterator = expiresAt.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Long> entry = iterator.next();
            if (entry.getValue() <= nowMillis) {
                data.remove(entry.getKey());
                iterator.remove();
                removed++;
            }
        }
        return removed;
    }

    public int size(long nowMillis) {
        sweep(nowMillis);
        return data.size();
    }

    public int clear() {
        int removed = data.size();
        data.clear();
        expiresAt.clear();
        return removed;
    }

    private void expireIfNeeded(String key, long nowMillis) {
        Long deadline = expiresAt.get(key);
        if (deadline != null && deadline <= nowMillis) {
            expiresAt.remove(key);
            data.remove(key);
        }
    }
}
