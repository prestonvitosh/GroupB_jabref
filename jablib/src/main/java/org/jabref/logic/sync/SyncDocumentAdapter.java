package org.jabref.logic.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jabref.logic.jabdrive.ChangeSet;
import org.jabref.logic.jabdrive.SyncDocument;

import org.jspecify.annotations.NullMarked;

/// Converts the sync documents a [org.jabref.logic.jabdrive.SyncTransport] exchanges into [PendingChange] values.
@NullMarked
public final class SyncDocumentAdapter {

    private SyncDocumentAdapter() {
    }

    public static List<PendingChange> fromChangeSet(ChangeSet changeSet) {
        List<PendingChange> changes = new ArrayList<>();
        changeSet.dirtyUpdates().forEach(document -> changes.add(fromDocument(document, PendingChange.Kind.UPDATE)));
        changeSet.newEntries().forEach(document -> changes.add(fromDocument(document, PendingChange.Kind.INSERT)));
        changeSet.tombstones().forEach(document -> changes.add(fromDocument(document, PendingChange.Kind.DELETE)));
        return List.copyOf(changes);
    }

    /// Queued changes first. An incoming change with the same id replaces the queued one.
    public static ChangeSet merge(List<PendingChange> queued, ChangeSet incoming) {
        Map<String, PendingChange> byId = new LinkedHashMap<>();
        queued.forEach(change -> byId.put(change.id(), change));
        fromChangeSet(incoming).forEach(change -> byId.put(change.id(), change));
        return toChangeSet(List.copyOf(byId.values()));
    }

    public static ChangeSet toChangeSet(List<PendingChange> changes) {
        Map<String, PendingChange> byId = new LinkedHashMap<>();
        changes.forEach(change -> byId.put(change.id(), change));
        List<SyncDocument> updates = new ArrayList<>();
        List<SyncDocument> inserts = new ArrayList<>();
        List<SyncDocument> tombstones = new ArrayList<>();
        for (PendingChange change : byId.values()) {
            SyncDocument document = toDocument(change);
            switch (change.kind()) {
                case UPDATE -> updates.add(document);
                case INSERT -> inserts.add(document);
                case DELETE -> tombstones.add(document);
            }
        }
        return new ChangeSet(updates, inserts, tombstones);
    }

    public static PendingChange fromDocument(SyncDocument document, PendingChange.Kind kind) {
        PendingChange.Kind storedKind = document.tombstone() ? PendingChange.Kind.DELETE : kind;
        return new PendingChange(
                document.id(),
                document.version(),
                document.contentHash(),
                document.entryType(),
                document.citationKey(),
                document.fields(),
                storedKind);
    }

    public static SyncDocument toDocument(PendingChange change) {
        if (change.kind() == PendingChange.Kind.DELETE) {
            return new SyncDocument(change.id(), change.baseVersion(), "", "", "", Map.of(), true);
        }
        return new SyncDocument(
                change.id(),
                change.baseVersion(),
                change.contentHash(),
                change.entryType(),
                change.citationKey(),
                change.fields(),
                false);
    }
}
