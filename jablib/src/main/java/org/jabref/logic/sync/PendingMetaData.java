package org.jabref.logic.sync;

import java.util.Map;

import org.jspecify.annotations.NullMarked;

/// Shared-library metadata recorded while the connection was down, and the snapshot it was edited from.
@NullMarked
public record PendingMetaData(Map<String, String> metaData, Map<String, String> base) {
    public PendingMetaData {
        metaData = Map.copyOf(metaData);
        base = Map.copyOf(base);
    }
}
