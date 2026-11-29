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

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.Test;

import com.minres.scviewer.database.IWaveformDb;
import com.minres.scviewer.database.ui.TrackEntry;
import com.minres.scviewer.e4.application.internal.util.ViewerSettings;

public class SignalAliasTest {
    @Test public void aliasesRoundTripPerTrackIncludingHiddenBitsWithoutChangingRecordingReferences() throws Exception {
        var source = new BitVectorExpansionTest.Signal("top.bus", 3);
        TrackEntry bus = new TrackEntry(source, null);
        bus.setAlias("Données = bus");
        bus.setExpanded(true);
        bus.waveforms.get(0).setAlias("Ready");
        bus.setExpanded(false);
        TrackEntry duplicate = new TrackEntry(source, null);
        duplicate.setAlias("Other label");
        var group = TrackEntry.group("Inputs", List.of(bus, duplicate), null);
        group.setExpanded(false);
        var tracks = new ArrayList<ViewerSettings.Track>();
        var capture = WaveformViewer.class.getDeclaredMethod("captureTracks", List.class, Integer.class, List.class);
        capture.setAccessible(true);
        capture.invoke(null, List.of(group), null, tracks);
        var settings = new ViewerSettings(tracks, List.of(), null, null, null, null, null, List.of());
        var state = new HashMap<String, String>();
        settings.replaceState(state);
        assertEquals("top.bus", state.get("SHOWN_WAVEFORM1"));
        assertEquals("Données = bus", state.get("SHOWN_WAVEFORM1.ALIAS"));
        assertEquals(settings, ViewerSettings.parse(state));
        var file = Files.createTempFile("signal-alias", ".scview");
        try {
            settings.write(file);
            assertEquals(settings, ViewerSettings.read(file));
        } finally { Files.deleteIfExists(file); }

        var reloadedSource = new BitVectorExpansionTest.Signal("top.bus", 3);
        IWaveformDb database = (IWaveformDb) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{IWaveformDb.class}, (proxy, method, args) ->
                    method.getName().equals("getStreamByName") && reloadedSource.getFullName().equals(args[0]) ? reloadedSource : null);
        var restored = new BitVectorExpansionTest().restore(settings, database).get(0);
        assertEquals(TrackEntry.HierState.CLOSED, restored.hierState);
        var restoredBus = restored.waveforms.get(0);
        assertSame(reloadedSource, restoredBus.waveform);
        assertEquals("Données = bus", restoredBus.getDisplayName());
        assertEquals("Other label", restored.waveforms.get(1).getDisplayName());
        assertEquals("Ready", restoredBus.waveforms.get(0).getDisplayName());
        restoredBus.setExpanded(true);
        assertEquals("Ready", restoredBus.waveforms.get(0).getDisplayName());
        assertEquals("top.bus", source.getFullName());

        restoredBus.setAlias("");
        tracks.clear();
        capture.invoke(null, List.of(restoredBus), null, tracks);
        state.put("SHOWN_WAVEFORM0.ALIAS", "stale alias");
        new ViewerSettings(tracks, List.of(), null, null, null, null, null, List.of()).replaceState(state);
        assertFalse("Clearing an alias must remove its persisted value", state.containsKey("SHOWN_WAVEFORM0.ALIAS"));
        assertEquals(source.getDisplayName(), restoredBus.getDisplayName());
    }

    @Test public void legacyAndBlankAliasesUseTheOriginalName() {
        var state = new HashMap<String, String>();
        state.put("SHOWN_WAVEFORMS", "1");
        state.put("SHOWN_WAVEFORM0", "top.ready");
        assertNull(ViewerSettings.parse(state).tracks().get(0).alias());
        state.put("SHOWN_WAVEFORM0.ALIAS", " \t");
        assertNull(ViewerSettings.parse(state).tracks().get(0).alias());
        assertFalse(ViewerSettings.parse(state).toMap().containsKey("SHOWN_WAVEFORM0.ALIAS"));
    }
}
