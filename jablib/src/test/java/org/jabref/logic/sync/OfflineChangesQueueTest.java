package org.jabref.logic.sync;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.jabref.logic.jabdrive.EntrySyncHasher;
import org.jabref.logic.shared.DBMSConnectionProperties;
import org.jabref.logic.shared.DBMSConnectionPropertiesBuilder;
import org.jabref.logic.shared.DBMSType;
import org.jabref.logic.shared.OfflineChanges;
import org.jabref.model.entry.BibEntry;
import org.jabref.model.entry.field.FieldFactory;
import org.jabref.model.entry.field.StandardField;
import org.jabref.model.entry.types.EntryTypeFactory;
import org.jabref.model.entry.types.StandardEntryType;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfflineChangesQueueTest {

    @TempDir
    Path directory;

    private DBMSConnectionProperties properties;
    private OfflineChanges offlineChanges;
    private OfflineChangesQueue queue;
    private final EntrySyncHasher hasher = new EntrySyncHasher();

    @BeforeEach
    void setUp() {
        properties = new DBMSConnectionPropertiesBuilder()
                .setType(DBMSType.POSTGRESQL)
                .setHost("localhost")
                .setPort(5432)
                .setDatabase("bib")
                .setUser("alice")
                .setPassword("secret")
                .createDBMSConnectionProperties();
        offlineChanges = OfflineChanges.load(directory, properties);
        queue = new OfflineChangesQueue(offlineChanges);
    }

    @Test
    void sqlRecordsRoundTripAsPendingChanges() {
        // [utest->req~jabdrive.offline-queue-contract~1]
        BibEntry hashed = new BibEntry(StandardEntryType.Article)
                .withCitationKey("Knuth1968")
                .withField(StandardField.TITLE, "The Art of Computer Programming");
        PendingChange update = new PendingChange("7", 3, "", "article", "Knuth1968", Map.of("title", "The Art of Computer Programming"), PendingChange.Kind.UPDATE);
        PendingChange created = new PendingChange("local-id", 1, "", "book", "", Map.of("title", "New"), PendingChange.Kind.INSERT);
        PendingChange removed = new PendingChange("2", 5, "", "", "", Map.of(), PendingChange.Kind.DELETE);

        queue.enqueue(List.of(update, created, removed));
        queue.enqueueMetaData(Map.of("databaseType", "bibtex"), Map.of("databaseType", "biblatex"));

        OfflineChangesQueue reloaded = new OfflineChangesQueue(OfflineChanges.load(directory, properties));
        assertEquals(List.of(
                new PendingChange("local-id", 1, hash("book", "", Map.of("title", "New")), "book", "", Map.of("title", "New"), PendingChange.Kind.INSERT),
                new PendingChange("7", 3, hasher.hash(hashed), "article", "Knuth1968", Map.of("title", "The Art of Computer Programming"), PendingChange.Kind.UPDATE),
                new PendingChange("2", 5, "", "", "", Map.of(), PendingChange.Kind.DELETE)), reloaded.peek());
        assertEquals(Optional.of(new PendingMetaData(Map.of("databaseType", "bibtex"), Map.of("databaseType", "biblatex"))), reloaded.peekMetaData());
        assertNull(offlineChanges.peek().stringIdUpdates());
    }

    @Test
    void jabDriveIdSurvivesReloadAndALaterEditKeepsTheFirstVersion() {
        queue.enqueue(List.of(new PendingChange("cuid-1", 4, "hash", "article", "", Map.of("title", "One"), PendingChange.Kind.UPDATE)));

        queue.enqueue(List.of(new PendingChange("cuid-1", 9, "hash", "article", "", Map.of("title", "Two"), PendingChange.Kind.UPDATE)));

        PendingChange pending = new OfflineChangesQueue(OfflineChanges.load(directory, properties)).peek().getFirst();
        assertEquals("cuid-1", pending.id());
        assertEquals(4, pending.baseVersion());
        assertEquals("Two", pending.fields().get("title"));
        assertEquals(PendingChange.Kind.UPDATE, pending.kind());
    }

    @Test
    void deletionAfterAnUpdateKeepsTheFirstVersion() {
        queue.enqueue(List.of(new PendingChange("7", 3, "", "article", "", Map.of("title", "A"), PendingChange.Kind.UPDATE)));

        queue.enqueue(List.of(new PendingChange("7", 8, "", "", "", Map.of(), PendingChange.Kind.DELETE)));

        assertEquals(List.of(new PendingChange("7", 3, "", "", "", Map.of(), PendingChange.Kind.DELETE)), queue.peek());
    }

    @Test
    void editOfAnInsertStaysAnInsert() {
        queue.enqueue(List.of(new PendingChange("local-1", 1, "", "book", "", Map.of("title", "New"), PendingChange.Kind.INSERT)));

        queue.enqueue(List.of(new PendingChange("local-1", 1, "", "book", "", Map.of("title", "Edited"), PendingChange.Kind.UPDATE)));

        List<PendingChange> pending = queue.peek();
        assertEquals(List.of(PendingChange.Kind.INSERT), pending.stream().map(PendingChange::kind).toList());
        assertEquals("Edited", pending.getFirst().fields().get("title"));
    }

    @Test
    void insertThenDeleteLeavesTheQueueEmpty() {
        queue.enqueue(List.of(new PendingChange("cuid-1", 1, "", "article", "", Map.of("title", "New"), PendingChange.Kind.INSERT)));

        queue.enqueue(List.of(new PendingChange("cuid-1", 1, "", "", "", Map.of(), PendingChange.Kind.DELETE)));

        assertTrue(queue.isEmpty());
    }

    @Test
    void acknowledgeDropsAcceptedEntriesAndKeepsMetadataUntilItIsAccepted() {
        queue.enqueue(List.of(
                new PendingChange("7", 3, "", "article", "", Map.of("title", "A"), PendingChange.Kind.UPDATE),
                new PendingChange("cuid-1", 1, "", "book", "", Map.of("title", "B"), PendingChange.Kind.INSERT)));
        queue.enqueueMetaData(Map.of("databaseType", "bibtex"), Map.of());

        queue.acknowledge(Set.of("7", "cuid-1"));

        assertEquals(List.of(), queue.peek());
        assertEquals(Optional.of(new PendingMetaData(Map.of("databaseType", "bibtex"), Map.of())), queue.peekMetaData());
        queue.acknowledgeMetaData();
        assertTrue(queue.isEmpty());
    }

    private String hash(String entryType, String citationKey, Map<String, String> fields) {
        BibEntry entry = new BibEntry(EntryTypeFactory.parse(entryType));
        if (!citationKey.isEmpty()) {
            entry.withCitationKey(citationKey);
        }
        fields.forEach((name, value) -> entry.withField(FieldFactory.parseField(name), value));
        return hasher.hash(entry);
    }
}
