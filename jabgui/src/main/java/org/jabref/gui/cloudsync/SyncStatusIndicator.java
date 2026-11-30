package org.jabref.gui.cloudsync;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;

import org.jabref.logic.l10n.Localization;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/// Shows the cloud synchronization status together with a "Sync now" button.
/// All state comes from the [SyncStatusViewModel]; this control only renders it.
@NullMarked
public class SyncStatusIndicator extends HBox {

    private static final DateTimeFormatter LAST_SYNCED_FORMAT = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault());

    private final Label statusLabel = new Label();
    private final Label pendingLabel = new Label();
    private final Button syncNowButton = new Button(Localization.lang("Sync now"));

    public SyncStatusIndicator(SyncStatusViewModel viewModel) {
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(8);
        getChildren().addAll(statusLabel, pendingLabel, syncNowButton);

        statusLabel.textProperty().bind(Bindings.createStringBinding(
                () -> statusText(viewModel.statusProperty().get()),
                viewModel.statusProperty()));
        statusLabel.getStyleClass().add("sync-status");

        pendingLabel.textProperty().bind(Bindings.createStringBinding(
                () -> pendingChangesText(viewModel.pendingChangesProperty().get()),
                viewModel.pendingChangesProperty()));
        pendingLabel.visibleProperty().bind(viewModel.pendingChangesProperty().greaterThan(0));
        pendingLabel.managedProperty().bind(pendingLabel.visibleProperty());

        Tooltip lastSyncedTooltip = new Tooltip();
        lastSyncedTooltip.textProperty().bind(Bindings.createStringBinding(
                () -> lastSyncedText(viewModel.lastSyncedProperty().get()),
                viewModel.lastSyncedProperty()));
        statusLabel.setTooltip(lastSyncedTooltip);

        syncNowButton.disableProperty().bind(viewModel.syncNowDisabledProperty());
        syncNowButton.setOnAction(_ -> viewModel.syncNow());
    }

    static String statusText(CloudSyncStatus status) {
        return switch (status) {
            case IDLE ->
                    Localization.lang("Ready to sync");
            case SYNCING ->
                    Localization.lang("Syncing");
            case SYNCED ->
                    Localization.lang("Synced");
            case CONFLICT ->
                    Localization.lang("Sync conflicts");
            case ERROR ->
                    Localization.lang("Sync failed");
            case OFFLINE ->
                    Localization.lang("Offline");
        };
    }

    static String pendingChangesText(int pendingChanges) {
        return Localization.lang("Pending changes: %0", Integer.toString(pendingChanges));
    }

    static String lastSyncedText(@Nullable Instant lastSynced) {
        if (lastSynced == null) {
            return Localization.lang("Not synced yet");
        }
        return Localization.lang("Last synced: %0", LAST_SYNCED_FORMAT.format(lastSynced));
    }
}
