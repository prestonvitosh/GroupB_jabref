---
parent: Code Howtos
has_children: true
---
# Remote Storage

JabRef supports kinds of remote storage:

- JabDrive
- SQL databases

The first one is the more modern approach allowing offline-work.
The second approach makes use of the SQL features of databases and require direct online connections.

More details in [JabDrive](remote-storage-jabdrive.md) and [SQL Storage](remote-storage-sql.md) respectively.

## Shared contract

JabDrive and a shared SQL database keep unsynchronized edits in different shapes. JabDrive sends a sync document through a sync transport. The SQL database stores the edit in `OfflineChanges`.

`org.jabref.logic.sync` is the contract between them:

- `PendingChange` is one edit, insert, or deletion. Its id is text. A SQL shared id is that integer written as text. Any other id belongs to JabDrive.
- `OfflineChangesQueue` reads and writes `OfflineChanges` as those changes. Metadata stays on the queue, and the SQL synchronizer replays it.
- `QueueBackedSyncTransport` pushes through a sync transport. The next push sends the queued changes together with the new ones. Only a push that fails before the remote accepts it is written to the queue. A lost response, after the remote has accepted the push, stays the remote's copy.

The SQL synchronizer replays integer records. JabDrive ids stored beside them stay in the file until that transport's push is accepted.

See [SQL storage](remote-storage-sql.md) and [JabDrive](remote-storage-jabdrive.md).
