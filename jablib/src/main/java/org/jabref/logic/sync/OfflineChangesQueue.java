package org.jabref.logic.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.jabref.logic.jabdrive.EntrySyncHasher;
import org.jabref.logic.shared.OfflineChanges;
import org.jabref.model.entry.BibEntry;
import org.jabref.model.entry.field.FieldFactory;
import org.jabref.model.entry.field.InternalField;
import org.jabref.model.entry.types.EntryTypeFactory;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// [PendingChangeQueue] backed by the shared-database offline file.
///
/// A decimal id is a SQL shared id and uses the integer records the SQL synchronizer replays.
/// Any other id is stored beside those records. The content hash is derived when the change is
/// read, because the SQL record stores the entry and not the hash.
@NullMarked
public final class OfflineChangesQueue implements PendingChangeQueue {

    private final OfflineChanges offlineChanges;
    private final EntrySyncHasher hasher = new EntrySyncHasher();

    public OfflineChangesQueue(OfflineChanges offlineChanges) {
        this.offlineChanges = offlineChanges;
    }

    @Override
    public synchronized void enqueue(List<PendingChange> changes) {
        // [impl->req~jabdrive.offline-queue-contract~1]
        changes.forEach(this::enqueueOne);
    }

    @Override
    public synchronized List<PendingChange> peek() {
        OfflineChanges.Recorded recorded = offlineChanges.peek();
        Map<String, PendingChange> byId = new LinkedHashMap<>();
        recorded.newEntries().forEach((id, state) -> byId.put(id, fromState(id, state, PendingChange.Kind.INSERT)));
        recorded.changedEntries().forEach((id, state) -> {
            String sharedId = Integer.toString(id);
            byId.put(sharedId, fromState(sharedId, state, PendingChange.Kind.UPDATE));
        });
        stringUpdates(recorded).forEach((id, state) -> byId.put(id, fromState(id, state, PendingChange.Kind.UPDATE)));
        recorded.removedEntries().forEach((id, version) -> byId.put(Integer.toString(id), deletion(Integer.toString(id), version)));
        stringRemovals(recorded).forEach((id, version) -> byId.put(id, deletion(id, version)));
        return List.copyOf(byId.values());
    }

    @Override
    public synchronized void acknowledge(Set<String> ids) {
        List<BibEntry> entries = new ArrayList<>();
        List<Integer> sharedIds = new ArrayList<>();
        for (String id : ids) {
            BibEntry entry = new BibEntry();
            entry.setId(id);
            sqlSharedId(id).ifPresent(sharedId -> {
                entry.getSharedBibEntryData().setSharedId(sharedId);
                sharedIds.add(sharedId);
            });
            entries.add(entry);
        }
        if (!entries.isEmpty()) {
            offlineChanges.forget(entries);
        }
        if (!sharedIds.isEmpty()) {
            offlineChanges.forgetRemovals(sharedIds);
        }
        offlineChanges.forgetStringIds(ids);
    }

    @Override
    public synchronized boolean isEmpty() {
        return offlineChanges.isEmpty();
    }

    @Override
    public synchronized void enqueueMetaData(Map<String, String> metaData, @Nullable Map<String, String> base) {
        offlineChanges.recordMetaData(metaData, base);
    }

    @Override
    public synchronized Optional<PendingMetaData> peekMetaData() {
        OfflineChanges.Recorded recorded = offlineChanges.peek();
        return Optional.ofNullable(recorded.metaData())
                       .map(metaData -> new PendingMetaData(metaData, Optional.ofNullable(recorded.metaDataBase()).orElse(Map.of())));
    }

    @Override
    public synchronized void acknowledgeMetaData() {
        offlineChanges.forgetMetaData();
    }

    private void enqueueOne(PendingChange change) {
        switch (change.kind()) {
            case INSERT -> enqueueInsert(change);
            case UPDATE -> {
                if (offlineChanges.peek().newEntries().containsKey(change.id())) {
                    enqueueInsert(change);
                } else {
                    enqueueUpdate(change);
                }
            }
            case DELETE -> enqueueDelete(change);
        }
    }

    private void enqueueInsert(PendingChange change) {
        BibEntry entry = entryFrom(change);
        sqlSharedId(change.id()).ifPresent(sharedId -> {
            entry.getSharedBibEntryData().setSharedId(sharedId);
            offlineChanges.forgetRemovals(List.of(sharedId));
        });
        offlineChanges.forget(List.of(entry));
        offlineChanges.forgetStringIds(List.of(change.id()));
        offlineChanges.recordInsert(List.of(entry));
    }

    private void enqueueUpdate(PendingChange change) {
        sqlSharedId(change.id()).ifPresentOrElse(sharedId -> {
            offlineChanges.forgetRemovals(List.of(sharedId));
            offlineChanges.forgetStringIds(List.of(change.id()));
            BibEntry entry = entryFrom(change);
            entry.getSharedBibEntryData().setSharedId(sharedId);
            offlineChanges.recordChange(entry);
        }, () -> offlineChanges.recordStringIdUpdate(change.id(), entryState(change)));
    }

    private void enqueueDelete(PendingChange change) {
        sqlSharedId(change.id()).ifPresentOrElse(sharedId -> {
            BibEntry entry = new BibEntry();
            entry.setId(change.id());
            entry.getSharedBibEntryData().setSharedId(sharedId);
            entry.getSharedBibEntryData().setVersion(change.baseVersion());
            offlineChanges.recordRemoval(List.of(entry));
            offlineChanges.forgetStringIds(List.of(change.id()));
        }, () -> offlineChanges.recordStringIdRemoval(change.id(), change.baseVersion()));
    }

    private PendingChange fromState(String id, OfflineChanges.EntryState state, PendingChange.Kind kind) {
        Map<String, String> fields = new LinkedHashMap<>(state.fields());
        String citationKey = Optional.ofNullable(fields.remove(InternalField.KEY_FIELD.getName())).orElse("");
        String contentHash = hash(state.entryType(), citationKey, fields);
        return new PendingChange(id, state.baseVersion(), contentHash, state.entryType(), citationKey, fields, kind);
    }

    private PendingChange deletion(String id, int baseVersion) {
        return new PendingChange(id, baseVersion, "", "", "", Map.of(), PendingChange.Kind.DELETE);
    }

    private String hash(String entryType, String citationKey, Map<String, String> fields) {
        BibEntry entry = new BibEntry(EntryTypeFactory.parse(entryType));
        if (!citationKey.isEmpty()) {
            entry.withCitationKey(citationKey);
        }
        fields.forEach((name, value) -> entry.withField(FieldFactory.parseField(name), value));
        return hasher.hash(entry);
    }

    private BibEntry entryFrom(PendingChange change) {
        BibEntry entry = new BibEntry(EntryTypeFactory.parse(change.entryType()));
        if (!change.citationKey().isEmpty()) {
            entry.withCitationKey(change.citationKey());
        }
        change.fields().forEach((name, value) -> {
            if (!InternalField.KEY_FIELD.getName().equals(name)) {
                entry.withField(FieldFactory.parseField(name), value);
            }
        });
        entry.setId(change.id());
        entry.getSharedBibEntryData().setVersion(change.baseVersion());
        return entry;
    }

    private static OfflineChanges.EntryState entryState(PendingChange change) {
        Map<String, String> fields = new TreeMap<>(change.fields());
        if (!change.citationKey().isEmpty()) {
            fields.put(InternalField.KEY_FIELD.getName(), change.citationKey());
        }
        return new OfflineChanges.EntryState(change.baseVersion(), change.entryType(), fields);
    }

    private static Optional<Integer> sqlSharedId(String id) {
        try {
            int parsed = Integer.parseInt(id);
            if (parsed < 0) {
                return Optional.empty();
            }
            return Optional.of(parsed);
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private static Map<String, OfflineChanges.EntryState> stringUpdates(OfflineChanges.Recorded recorded) {
        return Optional.ofNullable(recorded.stringIdUpdates()).orElse(Map.of());
    }

    private static Map<String, Integer> stringRemovals(OfflineChanges.Recorded recorded) {
        return Optional.ofNullable(recorded.stringIdRemovals()).orElse(Map.of());
    }
}
