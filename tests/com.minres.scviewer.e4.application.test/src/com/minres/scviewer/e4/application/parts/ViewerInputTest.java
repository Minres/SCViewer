/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.parts;

import static org.junit.Assert.*;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.minres.scviewer.database.IWaveformDb;
import com.minres.scviewer.database.ui.IWaveformView;
import com.minres.scviewer.database.ui.IWaveformZoom;
import com.minres.scviewer.e4.application.internal.util.DatabaseSessionManager;
import com.minres.scviewer.e4.application.internal.util.ViewerInput;
import org.eclipse.e4.core.services.events.IEventBroker;

public class ViewerInputTest {
    private static class Viewer extends WaveformViewer {
        int loads, errors;
        @Override protected void loadDatabase(Map<String, String> state) { loads++; }
        @Override protected void reportSettingsError(String title, String message) { errors++; }
    }

    private void config(Path path, List<File> files) throws Exception {
        java.util.Properties properties = new java.util.Properties();
        properties.setProperty("DATABASE_FILES", Integer.toString(files.size()));
        for (int i = 0; i < files.size(); i++)
            properties.setProperty("DATABASE_FILE" + i, files.get(i).getPath());
        try (var output = Files.newOutputStream(path)) { properties.store(output, "Test config"); }
    }

    @Test public void configOnlyOpensExistingAbsoluteAndRelativeRecordings() throws Exception {
        Path directory = Files.createTempDirectory("scviewer-input");
        Path first = Files.createFile(directory.resolve("first.vcd"));
        Path second = Files.createFile(directory.resolve("second.ftr"));
        Path legacy = Files.createTempFile(Path.of("").toAbsolutePath(), "scviewer-input", ".vcd");
        Path settings = directory.resolve("viewer.scview");
        Viewer viewer = new Viewer();
        try {
            config(settings, List.of(first.toFile(), new File("second.ftr"), legacy.getFileName().toFile(),
                    new File("missing.vcd")));
            viewer.setPartInput(List.of(), settings.toString());
            assertEquals(List.of(first.toFile(), second.toFile(), legacy.toFile()), viewer.filesToLoad);
            assertEquals(1, viewer.loads);
            assertEquals(0, viewer.errors);
            var field = WaveformViewer.class.getDeclaredField("partConfig");
            field.setAccessible(true);
            assertEquals(settings.toString(), field.get(viewer));
        } finally {
            viewer.closeDatabase();
            Files.deleteIfExists(settings); Files.delete(first); Files.delete(second); Files.delete(legacy); Files.delete(directory);
        }
    }

    @Test public void positionalConfigUsesTheSameInputPathWithoutDuplicateRecordings() throws Exception {
        Path directory = Files.createTempDirectory("scviewer-input");
        Path recording = Files.createFile(directory.resolve("data.vcd"));
        Path settings = directory.resolve("viewer.scview");
        Viewer viewer = new Viewer();
        try {
            config(settings, List.of(recording.toFile(), recording.toFile()));
            viewer.setPartInput(List.of(settings.toString()), "");
            viewer.setPartInput(List.of(settings.toString()), "");
            assertEquals(List.of(recording.toFile()), viewer.filesToLoad);
            assertEquals(2, viewer.loads);
            assertEquals(0, viewer.errors);
        } finally {
            viewer.closeDatabase();
            Files.deleteIfExists(settings); Files.delete(recording); Files.delete(directory);
        }
    }

    @Test public void explicitRecordingsOverrideTheConfigDatabaseListAndCurrentOpensItsDirectory() throws Exception {
        Path directory = Files.createTempDirectory("scviewer-input");
        Path recording = Files.createFile(directory.resolve("CURRENT"));
        Path settings = directory.resolve("viewer.scview");
        try {
            config(settings, List.of(new File("missing.vcd")));
            ViewerInput input = ViewerInput.resolve(List.of(recording.toString()), settings.toString());
            assertEquals(List.of(directory.toFile()), input.files());
            assertEquals(settings.toString(), input.config());
        } finally {
            Files.deleteIfExists(settings); Files.delete(recording); Files.delete(directory);
        }
    }

    @Test public void missingRecordingsOrInvalidConfigDoNotStartLoadingOrReplaceExistingInput() throws Exception {
        Path settings = Files.createTempFile("scviewer-input", ".scview");
        Viewer viewer = new Viewer();
        File existing = new File("keep-existing.vcd");
        viewer.filesToLoad.add(existing);
        try {
            config(settings, List.of(new File("absent-recording.vcd")));
            viewer.setPartInput(List.of(), settings.toString());
            Files.writeString(settings, "DATABASE_FILES=invalid\n");
            viewer.setPartInput(List.of(), settings.toString());
            Files.delete(settings);
            viewer.setPartInput(List.of(), settings.toString());
            assertEquals(3, viewer.errors);
            assertEquals(0, viewer.loads);
            assertEquals(List.of(existing), viewer.filesToLoad);
        } finally { viewer.closeDatabase(); Files.deleteIfExists(settings); }
    }

    @Test public void loadingSettingsIntoExistingViewersNeverOpensReferencedFiles() throws Exception {
        Path recording = Files.createTempFile("scviewer-referenced", ".vcd");
        Path settings = Files.createTempFile("scviewer-settings", ".scview");
        try {
            config(settings, List.of(recording.toFile()));
            for (boolean hasFiles : new boolean[] {false, true}) {
                Viewer viewer = new Viewer() {
                    @Override public void setPartInput(List<String> input, String config) {
                        fail("Loading settings must not open viewer input, even in an empty viewer");
                    }
                };
                var database = (IWaveformDb) Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] {IWaveformDb.class}, (proxy, method, args) ->
                                method.getName().equals("getAllWaves") ? List.of() : null);
                var sessions = new DatabaseSessionManager(() -> database, Runnable::run, db -> {}, db -> {}, 60000);
                var zoom = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IWaveformZoom.class},
                        (proxy, method, args) -> method.getName().equals("timeToString") ? "0" : null);
                var updates = new java.util.concurrent.atomic.AtomicInteger();
                var tracks = new java.util.ArrayList<com.minres.scviewer.database.ui.TrackEntry>();
                var pane = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IWaveformView.class},
                        (proxy, method, args) -> {
                            switch (method.getName()) {
                            case "getStreamList": return tracks;
                            case "getCursorList": return List.of();
                            case "getWaveformZoom": return zoom;
                            case "getCursorTime": case "getMarkerTime": return 0L;
                            case "getSelectedMarker": return 0;
                            case "update": updates.incrementAndGet(); return null;
                            default: return null;
                            }
                        });
                var broker = Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] {IEventBroker.class}, (proxy, method, args) -> true);
                for (var value : Map.of("sessions", sessions, "waveformPane", pane, "eventBroker", broker).entrySet()) {
                    var field = WaveformViewer.class.getDeclaredField(value.getKey());
                    field.setAccessible(true); field.set(viewer, value.getValue());
                }
                File original = new File("existing.vcd");
                if (hasFiles) viewer.filesToLoad.add(original);
                try {
                    viewer.loadState(settings.toString());
                    assertEquals(0, viewer.loads);
                    assertEquals(0, viewer.errors);
                    assertEquals(1, updates.get());
                    assertSame(database, viewer.getDatabase());
                    assertEquals(hasFiles ? List.of(original) : List.of(), viewer.filesToLoad);
                    assertEquals(settings, viewer.getSettingsFile());
                } finally { viewer.closeDatabase(); }
            }
        } finally { Files.delete(settings); Files.delete(recording); }
    }
}
