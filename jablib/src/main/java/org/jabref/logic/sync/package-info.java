/// Contract that lets a JabDrive transport and the shared SQL offline queue describe one pending change.
///
/// Start at [PendingChange] and [PendingChangeQueue]. [SyncDocumentAdapter] turns those changes into
/// [org.jabref.logic.jabdrive.SyncDocument] values. [OfflineChangesQueue] stores them in
/// [org.jabref.logic.shared.OfflineChanges]. [QueueBackedSyncTransport] pushes through a
/// [org.jabref.logic.jabdrive.SyncTransport] and leaves the changes in the queue when the push does not
/// reach the remote.
///
/// The SQL synchronizer stays in [org.jabref.logic.shared]. Git remotes stay in [org.jabref.logic.git].
///
/// @see <a href="https://devdocs.jabref.org/code-howtos/remote-storage.html">Remote storage</a>
@NullMarked
package org.jabref.logic.sync;

import org.jspecify.annotations.NullMarked;
