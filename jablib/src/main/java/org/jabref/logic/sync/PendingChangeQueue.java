package org.jabref.logic.sync;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// Pending mutations that have not reached a remote yet.
///
/// Records stay until [PendingChangeQueue#acknowledge] drops them, so a failed or interrupted send
/// can be tried again.
@NullMarked
public interface PendingChangeQueue {

    void enqueue(List<PendingChange> changes);

    List<PendingChange> peek();

    void acknowledge(Set<String> ids);

    boolean isEmpty();

    void enqueueMetaData(Map<String, String> metaData, @Nullable Map<String, String> base);

    Optional<PendingMetaData> peekMetaData();

    void acknowledgeMetaData();
}
