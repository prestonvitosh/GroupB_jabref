package org.jabref.logic.sync;

import java.util.stream.Collectors;

import org.jabref.logic.JabRefException;
import org.jabref.logic.jabdrive.AcceptedUpdate;
import org.jabref.logic.jabdrive.ChangeSet;
import org.jabref.logic.jabdrive.PullBatch;
import org.jabref.logic.jabdrive.PushResult;
import org.jabref.logic.jabdrive.SyncCheckpoint;
import org.jabref.logic.jabdrive.SyncResponseLostException;
import org.jabref.logic.jabdrive.SyncTransport;

import org.jspecify.annotations.NullMarked;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/// A [SyncTransport] that keeps a push in a [PendingChangeQueue] when the remote does not accept it.
///
/// Pull stays the remote feed. A [SyncResponseLostException] means the remote stored the push, so
/// those changes are left out of the queue. The next push sends the queue and the new change set
/// together; an identical resend keeps a write the remote already stored.
@NullMarked
public final class QueueBackedSyncTransport implements SyncTransport {

    private static final Logger LOGGER = LoggerFactory.getLogger(QueueBackedSyncTransport.class);

    private final SyncTransport remote;
    private final PendingChangeQueue queue;

    public QueueBackedSyncTransport(SyncTransport remote, PendingChangeQueue queue) {
        this.remote = remote;
        this.queue = queue;
    }

    @Override
    public PullBatch pull(SyncCheckpoint since) throws JabRefException {
        return remote.pull(since);
    }

    @Override
    public PushResult push(ChangeSet changeSet) throws JabRefException {
        // [impl->req~jabdrive.offline-queue-contract~1]
        ChangeSet toPush = SyncDocumentAdapter.merge(queue.peek(), changeSet);
        try {
            PushResult result = remote.push(toPush);
            queue.acknowledge(result.accepted().stream().map(AcceptedUpdate::id).collect(Collectors.toSet()));
            return result;
        } catch (SyncResponseLostException lost) {
            throw lost;
        } catch (JabRefException failure) {
            queue.enqueue(SyncDocumentAdapter.fromChangeSet(toPush));
            LOGGER.debug("Push did not reach the remote; the changes stay in the offline queue", failure);
            throw failure;
        }
    }
}
