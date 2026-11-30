package org.jabref.gui.cloudsync;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import static org.junit.jupiter.api.Assertions.assertEquals;

@NullMarked
@ResourceLock("Localization.lang")
class SyncStatusIndicatorTest {

    @Test
    void statusTextForOffline() {
        assertEquals("Offline", SyncStatusIndicator.statusText(CloudSyncStatus.OFFLINE));
    }

    @Test
    void statusTextForConflict() {
        assertEquals("Sync conflicts", SyncStatusIndicator.statusText(CloudSyncStatus.CONFLICT));
    }

    @Test
    void pendingChangesTextContainsCount() {
        assertEquals("Pending changes: 3", SyncStatusIndicator.pendingChangesText(3));
    }

    @Test
    void lastSyncedTextWithoutSyncSaysNotSyncedYet() {
        assertEquals("Not synced yet", SyncStatusIndicator.lastSyncedText(null));
    }

    @Test
    void lastSyncedTextContainsFormattedTime() {
        Instant syncTime = Instant.parse("2026-01-02T03:04:05Z");
        String expectedTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault()).format(syncTime);

        assertEquals("Last synced: " + expectedTime, SyncStatusIndicator.lastSyncedText(syncTime));
    }
}
