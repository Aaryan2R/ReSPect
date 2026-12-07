package io.github.aaryan2r.respect.protocol;

import java.util.List;

public record ArrayReply(List<RespValue> values) implements RespValue {
    public ArrayReply {
        values = values == null ? null : List.copyOf(values);
    }
}
