package org.jabref.logic.sync;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jabref.logic.JabRefException;
import org.jabref.logic.jabdrive.AcceptedUpdate;
import org.jabref.logic.jabdrive.ChangeSet;
import org.jabref.logic.jabdrive.InMemorySyncTransport;
import org.jabref.logic.jabdrive.PullBatch;
import org.jabref.logic.jabdrive.PushResult;
import org.jabref.logic.jabdrive.RejectedUpdate;
import org.jabref.logic.jabdrive.SyncCheckpoint;
import org.jabref.logic.jabdrive.SyncDocument;
import org.jabref.logic.jabdrive.SyncResponseLostException;
import org.jabref.logic.jabdrive.SyncTransport;
import org.jabref.logic.shared.DBMSConnectionPropertiesBuilder;
import org.jabref.logic.shared.DBMSType;
import org.jabref.logic.shared.OfflineChanges;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QueueBackedSyncTransportTest {

    @TempDir
    Path directory;

    private PendingChangeQueue queue;

    @BeforeEach
    void setUp() {
        OfflineChanges offlineChanges = OfflineChanges.load(directory, new DBMSConnectionPropertiesBuilder()
                .setType(DBMSType.POSTGRESQL)
                .setHost("localhost")
                .setPort(5432)
                .setDatabase("bib")
                .setUser("alice")
                .setPassword("secret")
                .createDBMSConnectionProperties());
        queue = new OfflineChangesQueue(offlineChanges);
    }

    @Test
    void failedPushIsSentAgainWithTheNextChangeSet() throws Exception {
        // [utest->req~jabdrive.offline-queue-contract~1]
        UnavailableTransport remote = new UnavailableTransport();
        QueueBackedSyncTransport transport = new QueueBackedSyncTransport(remote, queue);
        ChangeSet first = new ChangeSet(List.of(document("7", 3, "A")), List.of(), List.of());

        JabRefException failure = assertThrows(JabRefException.class, () -> transport.push(first));

        assertEquals("The remote is offline", failure.getMessage());
        assertEquals(List.of("7"), queue.peek().stream().map(PendingChange::id).toList());

        remote.available = true;
        PushResult result = transport.push(new ChangeSet(List.of(), List.of(document("cuid-1", 0, "B")), List.of()));

        assertEquals(List.of("7", "cuid-1"), result.accepted().stream().map(AcceptedUpdate::id).toList());
        assertEquals(List.of("A"), remote.pushed.dirtyUpdates().stream().map(document -> document.fields().get("title")).toList());
        assertEquals(List.of("B"), remote.pushed.newEntries().stream().map(document -> document.fields().get("title")).toList());
        assertTrue(queue.isEmpty());
    }

    @Test
    void rejectedPushStaysQueued() throws Exception {
        UnavailableTransport remote = new UnavailableTransport();
        QueueBackedSyncTransport transport = new QueueBackedSyncTransport(remote, queue);
        remote.available = false;
        assertThrows(JabRefException.class, () -> transport.push(new ChangeSet(List.of(document("7", 3, "A")), List.of(), List.of())));

        remote.available = true;
        remote.reject = true;
        PushResult result = transport.push(new ChangeSet(List.of(), List.of(), List.of()));

        assertEquals(List.of(), result.accepted());
        assertEquals(List.of("7"), result.rejected().stream().map(RejectedUpdate::id).toList());
        assertEquals(List.of("7"), queue.peek().stream().map(PendingChange::id).toList());
    }

    @Test
    void lostResponseIsNotQueuedAgain() {
        InMemorySyncTransport remote = new InMemorySyncTransport();
        remote.insert(document("e1", 3, "A"));
        remote.loseNextPushResponse();
        QueueBackedSyncTransport transport = new QueueBackedSyncTransport(remote, queue);

        assertThrows(SyncResponseLostException.class, () -> transport.push(new ChangeSet(List.of(document("e1", 3, "B")), List.of(), List.of())));

        assertTrue(queue.isEmpty());
        SyncDocument stored = remote.stored("e1").orElseThrow();
        assertEquals(4, stored.version());
        assertEquals("B", stored.fields().get("title"));
    }

    @Test
    void pullReadsTheRemoteAndLeavesTheQueueUntouched() throws Exception {
        InMemorySyncTransport remote = new InMemorySyncTransport();
        remote.insert(document("e1", 1, "A"));
        QueueBackedSyncTransport transport = new QueueBackedSyncTransport(remote, queue);

        PullBatch batch = transport.pull(SyncCheckpoint.EMPTY);

        assertEquals(List.of("e1"), batch.documents().stream().map(SyncDocument::id).toList());
        assertTrue(queue.isEmpty());
    }

    private static SyncDocument document(String id, int version, String title) {
        return new SyncDocument(id, version, "hash", "article", "", Map.of("title", title), false);
    }

    private static final class UnavailableTransport implements SyncTransport {
        private boolean available;
        private boolean reject;
        private ChangeSet pushed = new ChangeSet(List.of(), List.of(), List.of());

        @Override
        public PullBatch pull(SyncCheckpoint since) throws JabRefException {
            if (!available) {
                throw new JabRefException("The remote is offline");
            }
            return new PullBatch(List.of(), since);
        }

        @Override
        public PushResult push(ChangeSet changeSet) throws JabRefException {
            if (!available) {
                throw new JabRefException("The remote is offline");
            }
            pushed = changeSet;
            if (reject) {
                List<RejectedUpdate> rejected = new ArrayList<>();
                changeSet.dirtyUpdates().forEach(document -> rejected.add(new RejectedUpdate(document.id(), document.version())));
                changeSet.newEntries().forEach(document -> rejected.add(new RejectedUpdate(document.id(), document.version())));
                changeSet.tombstones().forEach(document -> rejected.add(new RejectedUpdate(document.id(), document.version())));
                return new PushResult(List.of(), rejected);
            }
            List<AcceptedUpdate> accepted = new ArrayList<>();
            changeSet.dirtyUpdates().forEach(document -> accepted.add(new AcceptedUpdate(document.id(), document.version() + 1)));
            changeSet.newEntries().forEach(document -> accepted.add(new AcceptedUpdate(document.id(), 1)));
            changeSet.tombstones().forEach(document -> accepted.add(new AcceptedUpdate(document.id(), document.version() + 1)));
            return new PushResult(accepted, List.of());
        }
    }
}
