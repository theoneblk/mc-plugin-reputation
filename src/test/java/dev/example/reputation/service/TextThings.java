package dev.example.reputation.service;

import dev.example.reputation.domain.AmendsKind;
import java.nio.charset.StandardCharsets;

/** Things owed as plain text; what is called "unknown" can't be read, like an item that no longer exists. */
public enum TextThings implements AmendsBook.ThingFormat {
    INSTANCE;

    @Override
    public byte[] write(AmendsKind kind, Object thing) {
        return ((String) thing).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Object read(AmendsKind kind, byte[] data) {
        String thing = new String(data, StandardCharsets.UTF_8);
        if (thing.equals("unknown")) {
            throw new IllegalArgumentException("unknown thing");
        }
        return thing;
    }
}
