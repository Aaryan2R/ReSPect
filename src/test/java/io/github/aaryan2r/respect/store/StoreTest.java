package io.github.aaryan2r.respect.store;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class StoreTest {
    @Test
    void setAndGetBinaryStringValues() {
        Store store = new Store();
        byte[] value = {0, (byte) 0xff};
        store.set("key", new StringValue(value));
        value[0] = 4;

        assertArrayEquals(new byte[] {0, (byte) 0xff},
                ((StringValue) store.get("key", 0)).bytes());
    }

    @Test
    void setWithoutDeadlineClearsExistingExpiry() {
        Store store = new Store();
        store.set("key", new StringValue(bytes("old")), 1000);
        store.set("key", new StringValue(bytes("new")));

        assertEquals(OptionalLong.empty(), store.expireAt("key", 0));
        assertEquals("new", text(((StringValue) store.get("key", 0)).bytes()));
    }

    @Test
    void lazyExpiryRemovesTheValueAndDeadline() {
        Store store = new Store();
        store.set("key", new StringValue(bytes("value")), 1000);

        assertEquals("value", text(((StringValue) store.get("key", 999)).bytes()));
        assertEquals(null, store.get("key", 1000));
        assertEquals(OptionalLong.empty(), store.expireAt("key", 1000));
    }

    @Test
    void ttlUsesMissingPersistentAndNearestSecondResults() {
        Store store = new Store();
        assertEquals(-2, store.ttlSeconds("missing", 0));
        store.set("persistent", new StringValue(bytes("v")));
        assertEquals(-1, store.ttlSeconds("persistent", 0));
        store.set("round-down", new StringValue(bytes("v")), 9400);
        store.set("round-up", new StringValue(bytes("v")), 9600);

        assertEquals(9, store.ttlSeconds("round-down", 0));
        assertEquals(10, store.ttlSeconds("round-up", 0));
    }

    @Test
    void preservingExpiryKeepsDeadlineAndSweepRemovesExpiredEntries() {
        Store store = new Store();
        store.set("key", new StringValue(bytes("1")), 1000);
        store.setPreservingExpiry("key", new StringValue(bytes("2")), 500);

        assertEquals(OptionalLong.of(1000), store.expireAt("key", 500));
        assertEquals(1, store.sweep(1000));
        assertEquals(0, store.size(1000));
        assertFalse(store.persist("key", 1000));
    }

    @Test
    void expiryUpdatesAndPersistenceRespectMissingKeys() {
        Store store = new Store();
        assertFalse(store.setExpireAt("missing", 1000, 0));
        store.set("key", new StringValue(bytes("v")));

        assertTrue(store.setExpireAt("key", 2000, 0));
        assertTrue(store.persist("key", 1000));
        assertEquals(OptionalLong.empty(), store.expireAt("key", 1000));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] value) {
        return new String(value, StandardCharsets.UTF_8);
    }
}
