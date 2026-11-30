package org.jabref.logic.sync;

import java.util.Map;

import org.jspecify.annotations.NullMarked;

/// One local mutation waiting to reach a remote.
///
/// The id is a string so a SQL shared id and a JabDrive id both fit. A SQL shared id is the decimal
/// text of that integer. [Kind#DELETE] carries the version the removal was made against; its entry
/// type, citation key, and fields are empty.
@NullMarked
public record PendingChange(
        String id,
        int baseVersion,
        String contentHash,
        String entryType,
        String citationKey,
        Map<String, String> fields,
        Kind kind) {

    public PendingChange {
        fields = Map.copyOf(fields);
    }

    /// How the change should be applied on the remote.
    public enum Kind {
        DELETE,
        INSERT,
        UPDATE
    }
}
