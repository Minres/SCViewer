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
import static org.junit.Assume.assumeTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.CombinedBitVectorWaveform;
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.EmptyWaveform;
import com.minres.scviewer.database.IEventList;
import com.minres.scviewer.database.ui.BitWaveform;
import com.minres.scviewer.database.ui.IWaveformView;
import com.minres.scviewer.database.ui.IWaveformZoom;
import com.minres.scviewer.database.ui.SignalValueFormatter;
import com.minres.scviewer.database.ui.TrackEntry;

public class SignalHoverTest {
    private Display display;
    private WaveformViewer viewer;

    @Before public void setup() throws Exception {
        assumeTrue("GTK integration tests require DISPLAY", !"gtk".equals(SWT.getPlatform())
                || System.getenv("DISPLAY") != null);
        display = new Display();
        viewer = new WaveformViewer();
        Object zoom = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IWaveformZoom.class},
                (proxy, method, args) -> switch (method.getName()) {
                case "getMinVisibleTime" -> 100L;
                case "getScale" -> 10L;
                default -> throw new AssertionError(method.getName());
                });
        Object pane = Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IWaveformView.class},
                (proxy, method, args) -> method.getName().equals("getWaveformZoom") ? zoom : null);
        var field = WaveformViewer.class.getDeclaredField("waveformPane");
        field.setAccessible(true); field.set(viewer, pane);
    }

    @After public void cleanup() {
        if (display == null) return;
        viewer.closeDatabase();
        for (Shell shell : display.getShells()) shell.dispose();
        while (display.readAndDispatch()) { }
        display.dispose();
    }

    private String hover(TrackEntry track, int x) throws Exception {
        Shell popup = new Shell(display);
        popup.setLayout(new org.eclipse.swt.layout.GridLayout());
        try {
            assertTrue(viewer.createSignalHover(popup, track, new Point(x, 0)));
            var control = popup.getChildren()[0];
            if (track.waveform.isBitVector() && track.waveform.getWidth() > 1) assertTrue("Bit-vector hover must be tabular", control instanceof Table);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            String loadingText = control instanceof Table ? "Value: …" : "Loading value…";
            while (hoverText(control).equals(loadingText)) {
                while (display.readAndDispatch()) { }
                assertTrue("Hover value was not loaded", System.nanoTime() < deadline);
                Thread.sleep(5);
            }
            if (control instanceof Table table) {
                assertEquals(2, table.getColumnCount());
                assertEquals("Format", table.getColumn(0).getText());
                assertEquals("Value", table.getColumn(1).getText());
                assertFalse("Hover table headers are intentionally hidden", table.getHeaderVisible());
                assertTrue(table.getLinesVisible());
                assertTrue(table.getColumn(0).getWidth() > 0);
                assertTrue(table.getColumn(1).getWidth() > 0);
                assertTrue("All hover rows must be visible", table.getClientArea().height
                        >= table.getHeaderHeight() + table.getItemCount() * table.getItemHeight());
            }
            return hoverText(control);
        } finally { popup.dispose(); }
    }

    private String hoverText(org.eclipse.swt.widgets.Control control) {
        if (control instanceof Label label) return label.getText();
        return java.util.Arrays.stream(((Table) control).getItems())
                .map(item -> item.getText(0) + ": " + item.getText(1)).collect(java.util.stream.Collectors.joining("\n"));
    }

    private BitVectorExpansionTest.Signal signal() {
        var signal = new BitVectorExpansionTest.Signal("top.bus", 8) {
            @Override public IEventList getEvents() {
                assertNull("Signal loading must not run on SWT", Display.getCurrent());
                return events;
            }
        };
        signal.events.put(100, BitVector.fromString(8, "00000001"));
        signal.events.put(150, BitVector.fromString(8, "11111111"));
        signal.events.put(200, BitVector.fromString(8, "00000010"));
        return signal;
    }

    @Test public void hoverUsesThePointerTimeWithScrollOffsetAndZoomAndDoesNotChangeTheCursorValue() throws Exception {
        var track = new TrackEntry(signal(), null);
        track.currentValue = "value at the main cursor";
        assertEquals("signed: 1\nunsigned: 1\nhex: 0x1\noct: 0o1", hover(track, 4)); // time 140
        assertEquals("signed: -1\nunsigned: 255\nhex: 0xFF\noct: 0o377", hover(track, 5)); // exact transition at 150
        assertEquals("signed: -1\nunsigned: 255\nhex: 0xFF\noct: 0o377", hover(track, 9)); // time 190
        assertEquals("signed: 2\nunsigned: 2\nhex: 0x2\noct: 0o2", hover(track, 10)); // time 200
        assertEquals("Value: ---", hover(track, -1)); // no value before the recording starts
        assertEquals("value at the main cursor", track.currentValue);
    }

    @Test public void hoverShowsEveryRadixForVectorsAndCombinedTracksRegardlessOfTheValueColumnFormat() throws Exception {
        var source = signal();
        var track = new TrackEntry(source, null);
        for (TrackEntry.ValueDisplay format : TrackEntry.ValueDisplay.values()) {
            track.valueDisplay = format;
            assertEquals("signed: -1\nunsigned: 255\nhex: 0xFF\noct: 0o377", hover(track, 5));
        }
        var combined = new CombinedBitVectorWaveform("combined", List.of(
                new CombinedBitVectorWaveform.SourceBit(source, 1), new CombinedBitVectorWaveform.SourceBit(source, 0)));
        assertEquals("signed: -1\nunsigned: 3\nhex: 0x3\noct: 0o3", hover(new TrackEntry(combined, null), 5));
    }

    @Test public void fiveBitAddressesUseTheSameHexadecimalValueInTheWaveformAndHover() throws Exception {
        var source = new BitVectorExpansionTest.Signal("core_trace_reg_addr_o", 5);
        source.events.put(100, BitVector.fromString(5, "00101"));
        source.events.put(150, BitVector.fromString(5, "01010"));
        source.events.put(200, BitVector.fromString(5, "11111"));
        var track = new TrackEntry(source, null);
        assertEquals("5", ((BitVector) source.events.get(100)[0]).toHexString());
        assertEquals("signed: 5\nunsigned: 5\nhex: 0x5\noct: 0o5", hover(track, 0));
        assertEquals("A", ((BitVector) source.events.get(150)[0]).toHexString());
        assertEquals("signed: 10\nunsigned: 10\nhex: 0xA\noct: 0o12", hover(track, 5));
        assertEquals("1F", ((BitVector) source.events.get(200)[0]).toHexString());
        assertEquals("signed: -1\nunsigned: 31\nhex: 0x1F\noct: 0o37", hover(track, 10));
    }

    @Test public void singleBitSignalsAndExpandedBitsNeverCreateAHoverOrLoadEvents() {
        var bit = new BitVectorExpansionTest.Signal("bit", 1) {
            @Override public IEventList getEvents() { throw new AssertionError("Scalar hover loaded events"); }
        };
        Shell popup = new Shell(display);
        try {
            for (var signal : List.of(bit, new BitWaveform(signal(), 3))) {
                assertFalse(viewer.createSignalHover(popup, new TrackEntry(signal, null), new Point(5, 0)));
                assertEquals(0, popup.getChildren().length);
            }
        } finally { popup.dispose(); }
    }

    @Test public void wideAndUnknownVectorsKeepTheirWidthAndFourStateValues() throws Exception {
        var wide = new BitVectorExpansionTest.Signal("wide", 65);
        wide.events.put(100, BitVector.fromString(65, "0" + "1".repeat(64)));
        assertEquals("signed: 18446744073709551615\nunsigned: 18446744073709551615"
                + "\nhex: 0xFFFFFFFFFFFFFFFF\noct: 0o1777777777777777777777", hover(new TrackEntry(wide, null), 0));
        var mixed = new BitVectorExpansionTest.Signal("mixed", 8);
        mixed.events.put(100, BitVector.fromString(8, "10xz0011"));
        assertEquals("signed: N/A (X/Z)\nunsigned: N/A (X/Z)\nhex: 0xX3\noct: 0o2X3",
                hover(new TrackEntry(mixed, null), 0));
        mixed.events.put(150, BitVector.fromString(8, "zzzzzzzz"));
        assertEquals("signed: N/A (X/Z)\nunsigned: N/A (X/Z)\nhex: 0xZZ\noct: 0oZZZ",
                hover(new TrackEntry(mixed, null), 5));
    }

    @Test public void realTimeHoverUsesSecondsEvenWhenTheRecordingUsesAnotherTimeScale() throws Exception {
        var real = new BitVectorExpansionTest.Signal("latency", 64) {
            @Override public boolean isBitVector() { return false; }
        };
        real.events.put(100, new DoubleVal(1.5e-6));
        var track = new TrackEntry(real, null);
        track.valueDisplay = TrackEntry.ValueDisplay.TIME;
        assertEquals("Value: 1.5us", hover(track, 0));
    }

    @Test public void realValuesUseTheSameFormattingAsTheValueColumnAndEmptyTracksHaveNoHover() throws Exception {
        var signal = signal();
        var real = new BitVectorExpansionTest.Signal("real", 0);
        real.events.put(100, new DoubleVal(0.0001));
        assertEquals("Value: 1.0E-4", hover(new TrackEntry(real, null), 0));
        assertEquals("---", SignalValueFormatter.format(null, TrackEntry.ValueDisplay.DEFAULT));
        Shell popup = new Shell(display);
        try {
            assertFalse(viewer.createSignalHover(popup, new TrackEntry(new EmptyWaveform("separator"), null), new Point(0, 0)));
            assertEquals(0, popup.getChildren().length);
        } finally { popup.dispose(); }
    }

    @Test public void closingThePopupRejectsPendingLazyLoadResults() throws Exception {
        CountDownLatch loading = new CountDownLatch(1), release = new CountDownLatch(1), finished = new CountDownLatch(1);
        var lazy = new BitVectorExpansionTest.Signal("lazy", 2) {
            @Override public IEventList getEvents() {
                assertNull(Display.getCurrent());
                loading.countDown();
                try { assertTrue(release.await(5, TimeUnit.SECONDS)); }
                catch (InterruptedException e) { throw new AssertionError(e); }
                finally { finished.countDown(); }
                return events;
            }
        };
        lazy.events.put(0, BitVector.fromString(2, "01"));
        Shell popup = new Shell(display);
        try {
            assertTrue(viewer.createSignalHover(popup, new TrackEntry(lazy, null), new Point(0, 0)));
            assertTrue(loading.await(5, TimeUnit.SECONDS));
            popup.dispose();
            release.countDown();
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            while (display.readAndDispatch()) { }
        } finally { release.countDown(); if (!popup.isDisposed()) popup.dispose(); }
    }
}
