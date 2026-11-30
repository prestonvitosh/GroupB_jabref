package org.jabref.logic.sync;

import java.util.List;
import java.util.Map;

import org.jabref.logic.jabdrive.ChangeSet;
import org.jabref.logic.jabdrive.SyncDocument;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyncDocumentAdapterTest {

    @Test
    void changeSetRoundTripsThroughPendingChanges() {
        SyncDocument update = new SyncDocument("e1", 2, "hash", "article", "Knuth1968", Map.of("title", "A"), false);
        SyncDocument created = new SyncDocument("e2", 0, "hash-2", "book", "", Map.of("year", "2026"), false);
        SyncDocument removed = new SyncDocument("e3", 4, "ignored", "article", "Old", Map.of("title", "Gone"), true);
        ChangeSet changeSet = new ChangeSet(List.of(update), List.of(created), List.of(removed));

        ChangeSet roundTrip = SyncDocumentAdapter.toChangeSet(SyncDocumentAdapter.fromChangeSet(changeSet));

        assertEquals(new ChangeSet(
                List.of(update),
                List.of(created),
                List.of(new SyncDocument("e3", 4, "", "", "", Map.of(), true))), roundTrip);
    }

    @Test
    void tombstoneIsStoredAsDeletion() {
        SyncDocument tombstone = new SyncDocument("e1", 2, "hash", "article", "key", Map.of("title", "A"), true);

        PendingChange change = SyncDocumentAdapter.fromDocument(tombstone, PendingChange.Kind.UPDATE);

        assertEquals(PendingChange.Kind.DELETE, change.kind());
        assertEquals(new SyncDocument("e1", 2, "", "", "", Map.of(), true), SyncDocumentAdapter.toDocument(change));
    }

    @Test
    void incomingChangeReplacesTheQueuedChangeWithTheSameId() {
        PendingChange queued = new PendingChange("e1", 2, "old-hash", "article", "", Map.of("title", "Old"), PendingChange.Kind.UPDATE);
        PendingChange kept = new PendingChange("e2", 1, "hash", "book", "", Map.of("title", "Kept"), PendingChange.Kind.INSERT);
        SyncDocument incoming = new SyncDocument("e1", 2, "new-hash", "article", "", Map.of("title", "New"), false);

        ChangeSet merged = SyncDocumentAdapter.merge(List.of(queued, kept), new ChangeSet(List.of(incoming), List.of(), List.of()));

        assertEquals(List.of(incoming), merged.dirtyUpdates());
        assertEquals(List.of(SyncDocumentAdapter.toDocument(kept)), merged.newEntries());
        assertEquals(List.of(), merged.tombstones());
    }
}
