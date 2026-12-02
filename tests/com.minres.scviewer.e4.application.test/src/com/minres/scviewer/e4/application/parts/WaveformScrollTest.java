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

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.minres.scviewer.database.EmptyWaveform;
import com.minres.scviewer.database.ui.IWaveformStyleProvider;
import com.minres.scviewer.database.ui.TrackEntry;
import com.minres.scviewer.database.ui.WaveformColors;
import com.minres.scviewer.database.ui.IWaveformView;
import com.minres.scviewer.database.ui.IWaveformZoom;
import com.minres.scviewer.database.ui.swt.WaveformViewFactory;

public class WaveformScrollTest {
    private Display display;
    private Shell shell;
    private IWaveformView view;
    private Canvas canvas;
    private ScrolledComposite names;
    private ScrolledComposite values;

    @Before
    public void createControls() {
        assumeTrue("GTK integration tests require DISPLAY", !"gtk".equals(SWT.getPlatform())
                || System.getenv("DISPLAY") != null);
        display = new Display();
        shell = new Shell(display);
        shell.setSize(1000, 500);
        IWaveformStyleProvider styles = new IWaveformStyleProvider() {
            @Override public Font getNameFont() { return display.getSystemFont(); }
            @Override public Font getNameFontHighlite() { return display.getSystemFont(); }
            @Override public int getTrackHeight() { return 20; }
            @Override public Color getColor(WaveformColors type) { return display.getSystemColor(SWT.COLOR_BLACK); }
            @Override public Color[] computeColor(String name) { return new Color[]{getColor(null)}; }
        };
        view = new WaveformViewFactory().createPanel(shell, styles);
        canvas = (Canvas) view.getWaveformControl();
        names = (ScrolledComposite) view.getNameControl().getParent();
        values = (ScrolledComposite) view.getValueControl().getParent();
        shell.layout(true, true);
        drainEvents();
    }

    @After
    public void disposeControls() {
        if (display == null) return;
        try {
            if (shell != null && !shell.isDisposed()) shell.dispose();
            drainEvents();
        } finally { display.dispose(); }
    }

    private List<TrackEntry> tracks(int count) {
        List<TrackEntry> tracks = new ArrayList<>();
        for (int i = 0; i < count; i++) tracks.add(new TrackEntry(new EmptyWaveform("track " + i), null));
        return tracks;
    }

    private void drainEvents() {
        int events = 0;
        while (display.readAndDispatch()) assertTrue("Layout must converge", ++events < 1000);
    }

    private Object invokeView(String method, Class<?>[] types, Object... arguments) {
        try {
            var target = view.getClass().getDeclaredMethod(method, types);
            target.setAccessible(true);
            return target.invoke(view, arguments);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private IWaveformZoom prepareWheelScrolling() {
        view.getStreamList().addAll(tracks(40));
        view.setMaxTime(10000000L);
        view.update();
        drainEvents();
        assertTrue("The waveform viewport must be laid out", canvas.getClientArea().width > 10);
        IWaveformZoom zoom = view.getWaveformZoom();
        zoom.setScale(100);
        zoom.setMinVisibleTime(500000L);
        canvas.getVerticalBar().setSelection(40);
        canvas.getVerticalBar().notifyListeners(SWT.Selection, new Event());
        drainEvents();
        return zoom;
    }

    private Event wheel(int type, int modifiers, int count) {
        Event event = new Event();
        event.stateMask = modifiers;
        event.count = count;
        event.detail = SWT.SCROLL_LINE;
        event.doit = true;
        canvas.notifyListeners(type, event);
        drainEvents();
        return event;
    }

    @Test public void shiftedAndNativeHorizontalWheelsPanOnceInEitherDirectionWithoutVerticalMovement() {
        IWaveformZoom zoom = prepareWheelScrolling();
        long baseline = zoom.getMinVisibleTime();
        long scale = zoom.getScale();
        long step = (canvas.getClientArea().width / 10) * scale;
        int verticalOrigin = ((Point) field(canvas, "origin")).y;
        for (int type : new int[]{SWT.MouseWheel, SWT.MouseHorizontalWheel}) {
            for (int modifiers : type == SWT.MouseWheel ? new int[]{SWT.SHIFT} : new int[]{SWT.SHIFT, 0}) {
                assertFalse(wheel(type, modifiers, -3).doit);
                assertEquals("Each event must pan exactly once", baseline + step, zoom.getMinVisibleTime());
                assertFalse(wheel(type, modifiers, 3).doit);
                assertEquals(baseline, zoom.getMinVisibleTime());
                assertEquals(scale, zoom.getScale());
                assertEquals(verticalOrigin, ((Point) field(canvas, "origin")).y);
            }
        }
    }

    @Test public void horizontalPanningReachesAndClampsAtBothRecordingEdges() {
        IWaveformZoom zoom = prepareWheelScrolling();
        long scale = zoom.getScale();
        long duration = zoom.getMaxVisibleTime() - zoom.getMinVisibleTime();
        long maximum = (10000000L - duration) / scale * scale;
        zoom.setMinVisibleTime(maximum - scale);
        wheel(SWT.MouseWheel, SWT.SHIFT, -3);
        assertEquals(maximum, zoom.getMinVisibleTime());
        wheel(SWT.MouseHorizontalWheel, SWT.SHIFT, -3);
        assertEquals(maximum, zoom.getMinVisibleTime());
        zoom.setMinVisibleTime(Long.MAX_VALUE);
        assertEquals(maximum, zoom.getMinVisibleTime());
        zoom.setMinVisibleTime(scale);
        wheel(SWT.MouseHorizontalWheel, SWT.SHIFT, 3);
        assertEquals(0, zoom.getMinVisibleTime());
        wheel(SWT.MouseWheel, SWT.SHIFT, 3);
        assertEquals(0, zoom.getMinVisibleTime());
        zoom.setMinVisibleTime(Long.MIN_VALUE);
        assertEquals(0, zoom.getMinVisibleTime());
        view.setMaxTime(duration / 2);
        zoom.setMinVisibleTime(scale);
        assertEquals("A recording shorter than the viewport must stay at its start", 0, zoom.getMinVisibleTime());
    }

    @Test public void controlWheelZoomsOnceAndZeroCountDoesNothing() {
        IWaveformZoom zoom = prepareWheelScrolling();
        int verticalOrigin = ((Point) field(canvas, "origin")).y;
        for (int type : new int[]{SWT.MouseWheel, SWT.MouseHorizontalWheel}) {
            zoom.setScale(100);
            zoom.setMinVisibleTime(500000L);
            long baseline = zoom.getMinVisibleTime();
            assertFalse(wheel(type, SWT.SHIFT, 0).doit);
            assertEquals(baseline, zoom.getMinVisibleTime());
            assertFalse(wheel(type, SWT.CTRL, 0).doit);
            assertEquals(100, zoom.getScale());
            assertFalse(wheel(type, SWT.CTRL | SWT.SHIFT, -3).doit);
            assertEquals("The display filter and widget listener must not both zoom", 110, zoom.getScale());
            assertEquals(verticalOrigin, ((Point) field(canvas, "origin")).y);
        }
    }

    @Test public void unmodifiedVerticalWheelRetainsNativeScrolling() {
        IWaveformZoom zoom = prepareWheelScrolling();
        long baseline = zoom.getMinVisibleTime();
        long scale = zoom.getScale();
        Event event = wheel(SWT.MouseWheel, 0, -3);
        assertTrue("Native vertical scrolling must remain enabled", event.doit);
        assertEquals(SWT.MouseWheel, event.type);
        assertEquals(baseline, zoom.getMinVisibleTime());
        assertEquals(scale, zoom.getScale());
    }

    @Test public void aliasesResizeTheNameColumnAndExposeTheRecordedPathInTheTooltip() {
        var source = new BitVectorExpansionTest.Signal("top.ready", 1);
        var track = view.addWaveform(source, -1);
        view.update();
        int originalWidth = (Integer) field(view, "nameContentWidth");
        track.setAlias("Ready signal with a much longer display name");
        view.update();
        assertTrue((Integer) field(view, "nameContentWidth") > originalWidth);
        Event hover = new Event();
        hover.x = 30;
        hover.y = track.vOffset + 2;
        view.getNameControl().notifyListeners(SWT.MouseMove, hover);
        assertEquals("top.ready", view.getNameControl().getToolTipText());
        hover.y = track.vOffset + track.height + 2;
        view.getNameControl().notifyListeners(SWT.MouseMove, hover);
        assertNull(view.getNameControl().getToolTipText());
        track.setAlias(null);
        view.update();
        assertEquals(originalWidth, field(view, "nameContentWidth"));
        hover.y = track.vOffset + 2;
        view.getNameControl().notifyListeners(SWT.MouseMove, hover);
        assertNull(view.getNameControl().getToolTipText());
        assertEquals("top.ready", source.getFullName());
    }

    private Object dropLocation(int y) {
        return invokeView("streamDropLocationAt", new Class<?>[]{int.class}, y);
    }

    private void moveTracks(List<TrackEntry> tracks, Object location) {
        invokeView("moveTracks", new Class<?>[]{List.class, location.getClass()}, tracks, location);
        drainEvents();
    }

    private void assertInsertionLine(int y, boolean expected) {
        Canvas namesCanvas = (Canvas) view.getNameControl();
        var bounds = namesCanvas.getClientArea();
        Image image = new Image(display, bounds.width, bounds.height);
        GC gc = new GC(image);
        try {
            gc.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
            gc.fillRectangle(bounds);
            Event paint = new Event();
            paint.gc = gc;
            namesCanvas.notifyListeners(SWT.Paint, paint);
            var data = image.getImageData();
            assertEquals(expected, display.getSystemColor(SWT.COLOR_RED).getRGB()
                    .equals(data.palette.getRGB(data.getPixel(bounds.width - 2, y))));
        } finally { gc.dispose(); image.dispose(); }
    }

    private WaveformViewer compositionViewer(java.util.function.Consumer<Runnable> dispatch) throws Exception {
        WaveformViewer viewer = new WaveformViewer();
        var pane = WaveformViewer.class.getDeclaredField("waveformPane");
        pane.setAccessible(true); pane.set(viewer, view);
        var synchronizer = WaveformViewer.class.getDeclaredField("sync");
        synchronizer.setAccessible(true);
        synchronizer.set(viewer, new org.eclipse.e4.ui.di.UISynchronize() {
            @Override public void asyncExec(Runnable runnable) { dispatch.accept(runnable); }
            @Override public void syncExec(Runnable runnable) { display.syncExec(runnable); }
            @Override protected boolean isUIThread(Thread thread) { return thread == display.getThread(); }
            @Override protected void showBusyWhile(Runnable runnable) { runnable.run(); }
            @Override protected boolean dispatchEvents() { return display.readAndDispatch(); }
        });
        return viewer;
    }

    private List<TrackEntry> scalarInputs() {
        var a = new BitVectorExpansionTest.Signal("a", 1);
        var b = new BitVectorExpansionTest.Signal("b", 1);
        a.events.put(0, com.minres.scviewer.database.BitVector.fromString(1, "0"));
        b.events.put(0, com.minres.scviewer.database.BitVector.fromString(1, "1"));
        TrackEntry first = view.addWaveform(a, -1), second = view.addWaveform(b, -1);
        view.update();
        return List.of(first, second);
    }

    private void waitUntil(java.util.function.BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            drainEvents();
            if (System.nanoTime() > deadline) fail("Timed out waiting for the combine job");
            Thread.sleep(5);
        }
    }

    @Test
    public void transactionStreamDisclosureCreatesGeneratorPaintersAndDoubleClickCollapsesThem() throws Exception {
        var source = GeneratorExpansionTest.stream();
        TrackEntry stream = view.addWaveform(source, -1);
        view.update();
        assertEquals(TrackEntry.HierState.CLOSED, stream.hierState);
        Event click = new Event(); click.button = 1; click.x = 6; click.y = 10;
        view.getNameControl().notifyListeners(SWT.MouseUp, click);
        drainEvents();
        assertEquals(TrackEntry.HierState.OPENED, stream.hierState);
        assertEquals(3, TrackEntry.visibleTracks(view.getStreamList()).size());
        var field = canvas.getClass().getDeclaredField("wave2painterMap");
        field.setAccessible(true);
        var painters = (java.util.Map<?, ?>) field.get(canvas);
        for (TrackEntry generator : stream.waveforms) {
            assertEquals("StreamPainter", painters.get(generator.waveform).getClass().getSimpleName());
            assertTrue(generator.height > 0);
            assertTrue(generator.vOffset >= stream.height);
        }
        TrackEntry first = stream.waveforms.get(0);
        Event doubleClick = new Event(); doubleClick.button = 1; doubleClick.x = 50; doubleClick.y = 10;
        view.getNameControl().notifyListeners(SWT.MouseDoubleClick, doubleClick);
        drainEvents();
        assertEquals(TrackEntry.HierState.CLOSED, stream.hierState);
        assertEquals(List.of(stream), TrackEntry.visibleTracks(view.getStreamList()));
        view.getNameControl().notifyListeners(SWT.MouseUp, click);
        drainEvents();
        assertSame(first, stream.waveforms.get(0));
    }

    @Test
    public void combinesInRequestedOrderWithoutRemovingSourcesAndSupportsExpansion() throws Exception {
        var inputs = scalarInputs();
        TrackEntry tail = view.addWaveform(new EmptyWaveform("tail"), -1);
        view.setSelection(new StructuredSelection(List.of(inputs.get(1), inputs.get(0))));
        WaveformViewer viewer = compositionViewer(display::asyncExec);
        try {
            assertEquals(inputs, viewer.selectedBits());
            assertTrue(viewer.canCombineSelectedBits());
            viewer.combineBits("bus", List.of(inputs.get(1), inputs.get(0)));
            waitUntil(() -> view.getStreamList().size() == 4);
            TrackEntry bus = view.getStreamList().get(2);
            assertEquals("bus", bus.waveform.getDisplayName());
            assertEquals("10", bus.waveform.getEventsBeforeTime(0)[0].toString());
            assertEquals(List.of(inputs.get(0), inputs.get(1), bus, tail), view.getStreamList());
            assertSame(bus, ((StructuredSelection) view.getSelection()).getFirstElement());
            view.setGroupExpanded(bus, true);
            assertEquals(6, TrackEntry.visibleTracks(view.getStreamList()).size());
            waitUntil(() -> "b'1".equals(bus.waveforms.get(0).currentValue) && "b'0".equals(bus.waveforms.get(1).currentValue));
            assertEquals("b'1", bus.waveforms.get(0).currentValue);
            assertEquals("b'0", bus.waveforms.get(1).currentValue);
            view.setGroupExpanded(bus, false);
            assertEquals(4, TrackEntry.visibleTracks(view.getStreamList()).size());
            view.deleteSelectedTracks(); drainEvents();
            assertEquals(List.of(inputs.get(0), inputs.get(1), tail), view.getStreamList());
        } finally { viewer.closeDatabase(); }
    }

    @Test
    public void combinedVectorsAreTopLevelAfterLastSelectedBitsContainingRoot() throws Exception {
        var inputs = scalarInputs();
        var source = new BitVectorExpansionTest.Signal("original bus", 2);
        source.events.put(0, com.minres.scviewer.database.BitVector.fromString(2, "10"));
        TrackEntry bus = new TrackEntry(source, null);
        bus.setExpanded(true);
        var originalBits = List.copyOf(bus.waveforms);
        TrackEntry inner = TrackEntry.group("inner", List.of(bus, inputs.get(1)), null);
        TrackEntry outer = TrackEntry.group("outer", List.of(inner), null);
        TrackEntry tail = new TrackEntry(new EmptyWaveform("tail"), null);
        view.getStreamList().clear();
        view.getStreamList().addAll(List.of(inputs.get(0), outer, tail));
        view.update();
        WaveformViewer viewer = compositionViewer(display::asyncExec);
        try {
            viewer.combineBits("from bus", List.of(originalBits.get(1), originalBits.get(0)));
            waitUntil(() -> view.getStreamList().size() == 4);
            TrackEntry combined = view.getStreamList().get(2);
            assertEquals("from bus", combined.waveform.getDisplayName());
            assertEquals(List.of(inputs.get(0), outer, combined, tail), view.getStreamList());
            assertEquals(List.of(bus, inputs.get(1)), inner.waveforms);
            assertEquals(originalBits, bus.waveforms);
            viewer.combineBits("mixed", List.of(originalBits.get(0), inputs.get(0)));
            waitUntil(() -> view.getStreamList().size() == 5);
            TrackEntry mixed = view.getStreamList().get(2);
            assertEquals("mixed", mixed.waveform.getDisplayName());
            assertEquals("10", mixed.waveform.getEventsBeforeTime(0)[0].toString());
            assertEquals(List.of(inputs.get(0), outer, mixed, combined, tail), view.getStreamList());
            assertEquals(originalBits, bus.waveforms);
        } finally { viewer.closeDatabase(); }
    }

    @Test
    public void closingViewerRejectsACombineResultAlreadyQueuedForPublication() throws Exception {
        var inputs = scalarInputs();
        var pending = new java.util.concurrent.CopyOnWriteArrayList<Runnable>();
        WaveformViewer viewer = compositionViewer(pending::add);
        viewer.combineBits("bus", inputs);
        waitUntil(() -> !pending.isEmpty());
        viewer.closeDatabase();
        pending.forEach(Runnable::run);
        assertEquals(inputs, view.getStreamList());
        assertFalse(viewer.canCombineSelectedBits());
    }

    private List<org.eclipse.swt.widgets.Control> descendants(org.eclipse.swt.widgets.Composite parent) {
        var controls = new ArrayList<org.eclipse.swt.widgets.Control>();
        for (var child : parent.getChildren()) {
            controls.add(child);
            if (child instanceof org.eclipse.swt.widgets.Composite composite) controls.addAll(descendants(composite));
        }
        return controls;
    }

    @Test
    public void combineDialogLabelsDestinationBitsAndAllowsReorderingAndNameValidation() {
        var inputs = scalarInputs();
        class Dialog extends com.minres.scviewer.e4.application.handlers.CombineBitsHandler.CombineDialog {
            Dialog() { super(shell, inputs); }
            void accept() { okPressed(); }
        }
        Dialog dialog = new Dialog();
        dialog.create();
        try {
            var controls = descendants(dialog.getShell());
            var table = (org.eclipse.swt.widgets.Table) controls.stream()
                    .filter(org.eclipse.swt.widgets.Table.class::isInstance).findFirst().orElseThrow();
            assertEquals("1", table.getItem(0).getText(0));
            assertEquals("a", table.getItem(0).getText(1));
            var down = (org.eclipse.swt.widgets.Button) controls.stream()
                    .filter(control -> control instanceof org.eclipse.swt.widgets.Button button
                            && button.getText().equals("Move down")).findFirst().orElseThrow();
            down.notifyListeners(SWT.Selection, new Event());
            assertEquals("b", table.getItem(0).getText(1));
            var name = (org.eclipse.swt.widgets.Text) controls.stream()
                    .filter(org.eclipse.swt.widgets.Text.class::isInstance).findFirst().orElseThrow();
            name.setText(" "); dialog.accept();
            assertNull(dialog.getRequest()); assertFalse(dialog.getShell().isDisposed());
            name.setText("ordered"); dialog.accept();
            assertEquals("ordered", dialog.getRequest().name());
            assertEquals(List.of(inputs.get(1), inputs.get(0)), dialog.getRequest().bits());
        } finally { if (dialog.getShell() != null && !dialog.getShell().isDisposed()) dialog.close(); }
    }

    @Test public void signalLabelFontIsReusedReplacedAndDisposedWithCanvas() throws Exception {
        var method = canvas.getClass().getDeclaredMethod("signalFont", org.eclipse.swt.graphics.GC.class);
        method.setAccessible(true);
        Font cached;
        Font replacement;
        Font larger = new Font(display, "monospace", 32, SWT.NORMAL);
        var gc = new org.eclipse.swt.graphics.GC(canvas);
        try {
            cached = (Font)method.invoke(canvas, gc);
            assertSame(cached, method.invoke(canvas, gc));
            gc.setFont(larger);
            replacement = (Font)method.invoke(canvas, gc);
            assertNotSame(cached, replacement);
            assertTrue(cached.isDisposed());
            assertFalse(replacement.isDisposed());
        } finally { gc.dispose(); larger.dispose(); }
        canvas.dispose();
        assertTrue(replacement.isDisposed());
    }

    @Test public void lazySignalReadsStayOffSwtAndQueuedUpdatesSurviveDisposal() throws Exception {
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var source = new BitVectorExpansionTest.Signal("lazy", 4) {
            @Override public com.minres.scviewer.database.IEventList getEvents() {
                assertNull("Lazy signal read on SWT", Display.getCurrent());
                reads.incrementAndGet();
                return events;
            }
        };
        source.events.put(0, com.minres.scviewer.database.BitVector.fromString(4, "1010"));
        TrackEntry track = view.addWaveform(source, -1);
        view.setCursorTime(0); view.update();
        waitUntil(() -> !track.currentValue.equals("---") && reads.get() > 0);
        invokeView("asyncUpdate", new Class<?>[]{org.eclipse.swt.widgets.Widget.class}, canvas);
        shell.dispose();
        drainEvents();
    }

    @Test public void disposingPressedImageButtonStopsItsRepeatTimer() throws Exception {
        Class<?> type = view.getClass().getClassLoader().loadClass(
                "com.minres.scviewer.database.ui.swt.internal.slider.ImageButton");
        var button = (org.eclipse.swt.widgets.Composite) type.getConstructor(org.eclipse.swt.widgets.Composite.class, int.class)
                .newInstance(shell, SWT.NONE);
        type.getMethod("setAutoFire", boolean.class).invoke(button, true);
        button.notifyListeners(SWT.MouseDown, new Event());
        var field = type.getDeclaredField("actionTimer"); field.setAccessible(true);
        Runnable timer = (Runnable) field.get(button);
        button.dispose();
        timer.run();
        drainEvents();
    }

    @Test public void twoRapidCombineCommandsBothCreateVectors() throws Exception {
        var inputs = scalarInputs();
        WaveformViewer viewer = compositionViewer(display::asyncExec);
        try {
            viewer.combineBits("first", inputs);
            viewer.combineBits("second", inputs);
            waitUntil(() -> view.getStreamList().size() == 4);
            assertEquals(java.util.Set.of("first", "second"), view.getStreamList().stream()
                    .filter(track -> track.waveform instanceof com.minres.scviewer.database.CombinedBitVectorWaveform)
                    .map(track -> track.waveform.getDisplayName()).collect(java.util.stream.Collectors.toSet()));
        } finally { viewer.closeDatabase(); }
    }

    @Test
    public void bitvectorDisclosureUpdatesAllPanesAndCursorValues() throws Exception {
        var source = new BitVectorExpansionTest.Signal("bus", 4);
        source.events.put(10, com.minres.scviewer.database.BitVector.fromString(4, "10xz"));
        source.events.put(20, com.minres.scviewer.database.BitVector.fromString(4, "0011"));
        TrackEntry bus = view.addWaveform(source, -1);
        view.setMaxTime(30);
        view.setCursorTime(10);
        view.update();
        assertEquals(TrackEntry.HierState.CLOSED, bus.hierState);
        Event event = new Event();
        event.button = 1;
        event.x = 8;
        event.y = 5;
        view.getNameControl().notifyListeners(SWT.MouseUp, event);
        drainEvents();
        assertEquals(TrackEntry.HierState.OPENED, bus.hierState);
        waitUntil(() -> bus.waveforms.stream().map(track -> track.currentValue).toList().equals(List.of("b'1", "b'0", "b'x", "b'z")));
        assertEquals(List.of("b'1", "b'0", "b'x", "b'z"),
                bus.waveforms.stream().map(track -> track.currentValue).toList());
        view.setCursorTime(20);
        view.update();
        waitUntil(() -> bus.waveforms.stream().map(track -> track.currentValue).toList().equals(List.of("b'0", "b'0", "b'1", "b'1")));
        assertEquals(List.of("b'0", "b'0", "b'1", "b'1"),
                bus.waveforms.stream().map(track -> track.currentValue).toList());
        view.getNameControl().notifyListeners(SWT.MouseUp, event);
        assertEquals(TrackEntry.HierState.CLOSED, bus.hierState);
        view.getNameControl().notifyListeners(SWT.MouseDoubleClick, event);
        assertEquals(TrackEntry.HierState.OPENED, bus.hierState);
        assertEquals(5, TrackEntry.visibleTracks(view.getStreamList()).size());
    }

    @Test
    public void dragIndicatorMatchesInsertionAndClearsAfterDrop() {
        List<TrackEntry> tracks = tracks(3);
        view.getStreamList().addAll(tracks);
        drainEvents();
        Object location = dropLocation(25);
        invokeView("setStreamDropLocation", new Class<?>[]{location.getClass()}, location);
        assertInsertionLine(20, true);
        moveTracks(List.of(tracks.get(2)), location);
        assertEquals(List.of(tracks.get(0), tracks.get(2), tracks.get(1)), view.getStreamList());
        assertInsertionLine(20, false);
    }

    @Test
    public void bottomInsertionUsesTheEndOfTheLastTrack() {
        List<TrackEntry> tracks = tracks(3);
        view.getStreamList().addAll(tracks);
        drainEvents();
        Object location = dropLocation(100);
        invokeView("setStreamDropLocation", new Class<?>[]{location.getClass()}, location);
        assertInsertionLine(60, true);
        moveTracks(List.of(tracks.get(0)), location);
        assertEquals(List.of(tracks.get(1), tracks.get(2), tracks.get(0)), view.getStreamList());
    }

    @Test
    public void groupedInsertionUsesTheVisibleChildAndRejectsCycles() {
        List<TrackEntry> tracks = tracks(3);
        TrackEntry group = TrackEntry.group("group", List.of(tracks.get(0), tracks.get(1)), null);
        view.getStreamList().addAll(List.of(group, tracks.get(2)));
        drainEvents();
        Object location = dropLocation(45);
        assertEquals(false, invokeView("canDropTracks", new Class<?>[]{List.class, location.getClass()}, List.of(group), location));
        invokeView("setStreamDropLocation", new Class<?>[]{location.getClass()}, location);
        assertInsertionLine(40, true);
        moveTracks(List.of(tracks.get(2)), location);
        assertEquals(List.of(group), view.getStreamList());
        assertEquals(List.of(tracks.get(0), tracks.get(2), tracks.get(1)), group.waveforms);
    }

    @Test
    public void draggingBitsOutOfRecordedAndCombinedVectorsCreatesIndependentTracks() {
        var source = new BitVectorExpansionTest.Signal("bus", 2);
        source.events.put(0, com.minres.scviewer.database.BitVector.fromString(2, "10"));
        var combined = new com.minres.scviewer.database.CombinedBitVectorWaveform("combined", List.of(
                new com.minres.scviewer.database.CombinedBitVectorWaveform.SourceBit(source, 1),
                new com.minres.scviewer.database.CombinedBitVectorWaveform.SourceBit(source, 0)));
        for (var waveform : List.of(source, combined)) {
            TrackEntry bus = new TrackEntry(waveform, null);
            bus.setExpanded(true);
            TrackEntry outer = TrackEntry.group("outer", List.of(bus), null);
            TrackEntry tail = new TrackEntry(new EmptyWaveform("tail"), null);
            view.getStreamList().clear();
            view.getStreamList().addAll(List.of(outer, tail));
            view.update();
            var bits = List.copyOf(bus.waveforms);
            TrackEntry bit = bits.get(0);
            bit.valueDisplay = TrackEntry.ValueDisplay.SIGNED;
            bit.waveDisplay = TrackEntry.WaveDisplay.STEP_WISE;
            bit.setAlias("Ready");
            view.setSelection(new StructuredSelection(bit));

            moveTracks(List.of(bit), dropLocation(tail.vOffset));
            assertEquals(bits, bus.waveforms);
            assertEquals(3, view.getStreamList().size());
            TrackEntry copy = view.getStreamList().get(1);
            assertNotSame(bit, copy);
            assertSame(bit.waveform, copy.waveform);
            assertEquals(bit.valueDisplay, copy.valueDisplay);
            assertEquals(bit.waveDisplay, copy.waveDisplay);
            assertEquals("Ready", copy.getAlias());
            copy.setAlias("Copied ready");
            assertEquals("Ready", bit.getAlias());
            assertSame(copy, ((StructuredSelection) view.getSelection()).getFirstElement());
            copy.valueDisplay = TrackEntry.ValueDisplay.BINARY;
            assertEquals(TrackEntry.ValueDisplay.SIGNED, bit.valueDisplay);

            // The extracted track moves normally on subsequent drags.
            moveTracks(List.of(copy), dropLocation(10000));
            assertEquals(List.of(outer, tail, copy), view.getStreamList());
            assertEquals(bits, bus.waveforms);
            assertSame(copy, view.getStreamList().get(2));
        }
    }

    @Test
    public void draggingGeneratorOutOfItsStreamCreatesAnIndependentDisplayCopy() {
        for (boolean nested : List.of(false, true)) {
            view.getStreamList().clear();
            TrackEntry stream = new TrackEntry(GeneratorExpansionTest.stream(), null);
            stream.setExpanded(true);
            TrackEntry root = nested ? TrackEntry.group("outer", List.of(stream), null) : stream;
            TrackEntry tail = new TrackEntry(new EmptyWaveform("tail"), null);
            view.getStreamList().addAll(List.of(root, tail));
            view.update();
            var generators = List.copyOf(stream.waveforms);
            TrackEntry original = generators.get(0);
            original.valueDisplay = TrackEntry.ValueDisplay.SIGNED;
            original.waveDisplay = TrackEntry.WaveDisplay.STEP_WISE;
            view.setSelection(new StructuredSelection(original));
            moveTracks(List.of(original), dropLocation(tail.vOffset));
            assertEquals(generators, stream.waveforms);
            TrackEntry copy = view.getStreamList().get(1);
            assertNotSame(original, copy);
            assertSame(original.waveform, copy.waveform);
            assertEquals(original.valueDisplay, copy.valueDisplay);
            assertEquals(original.waveDisplay, copy.waveDisplay);
            assertSame(copy, ((StructuredSelection) view.getSelection()).getFirstElement());
            copy.valueDisplay = TrackEntry.ValueDisplay.BINARY;
            assertEquals(TrackEntry.ValueDisplay.SIGNED, original.valueDisplay);
            moveTracks(List.of(copy), dropLocation(10000));
            assertEquals(List.of(root, tail, copy), view.getStreamList());
            assertEquals(generators, stream.waveforms);
            view.setGroupExpanded(stream, false);
            view.setGroupExpanded(stream, true);
            assertSame(original, stream.waveforms.get(0));
        }
    }

    @Test
    public void draggingGeneratorsAndAnOrdinaryTrackIntoAGroupKeepsTheGeneratorChildren() {
        TrackEntry stream = new TrackEntry(GeneratorExpansionTest.stream(), null);
        stream.setExpanded(true);
        TrackEntry ordinary = new TrackEntry(new EmptyWaveform("ordinary"), null);
        TrackEntry anchor = new TrackEntry(new EmptyWaveform("anchor"), null);
        TrackEntry destination = TrackEntry.group("destination", List.of(anchor), null);
        view.getStreamList().addAll(List.of(stream, ordinary, destination));
        view.update();
        var generators = List.copyOf(stream.waveforms);
        moveTracks(List.of(generators.get(0), generators.get(1), ordinary), dropLocation(anchor.vOffset));
        assertEquals(generators, stream.waveforms);
        assertEquals(List.of(stream, destination), view.getStreamList());
        assertEquals(4, destination.waveforms.size());
        for (int i = 0; i < 2; i++) {
            assertNotSame(generators.get(i), destination.waveforms.get(i));
            assertSame(generators.get(i).waveform, destination.waveforms.get(i).waveform);
        }
        assertSame(ordinary, destination.waveforms.get(2));
        assertSame(anchor, destination.waveforms.get(3));
    }

    @Test
    public void reorderingGeneratorsWithinTheirStreamMovesOriginalChildren() {
        TrackEntry stream = new TrackEntry(GeneratorExpansionTest.stream(), null);
        stream.setExpanded(true);
        view.getStreamList().add(stream);
        view.update();
        var generators = List.copyOf(stream.waveforms);
        moveTracks(List.of(generators.get(1)), dropLocation(generators.get(0).vOffset));
        assertSame(generators.get(1), stream.waveforms.get(0));
        assertSame(generators.get(0), stream.waveforms.get(1));
        assertEquals(List.of(stream), view.getStreamList());
    }

    @Test
    public void groupingGeneratorChildrenAndMovingTheGroupOutKeepsTheStreamIntact() {
        TrackEntry stream = new TrackEntry(GeneratorExpansionTest.stream(), null);
        stream.setExpanded(true);
        var generators = List.copyOf(stream.waveforms);
        generators.get(0).waveDisplay = TrackEntry.WaveDisplay.STEP_WISE;
        TrackEntry outer = TrackEntry.group("outer", List.of(stream), null);
        view.getStreamList().add(outer);
        view.update();
        view.setSelection(new StructuredSelection(List.of(generators.get(1), generators.get(0))));
        TrackEntry group = view.groupSelectedTracks("generators");
        assertNotNull(group);
        assertEquals(List.of(stream, group), outer.waveforms);
        assertSame(group, ((StructuredSelection) view.getSelection()).getFirstElement());
        assertEquals(generators, stream.waveforms);
        for (int i = 0; i < 2; i++) {
            assertNotSame(generators.get(i), group.waveforms.get(i));
            assertSame(generators.get(i).waveform, group.waveforms.get(i).waveform);
            assertEquals(generators.get(i).waveDisplay, group.waveforms.get(i).waveDisplay);
        }
        moveTracks(List.of(group), dropLocation(10000));
        assertEquals(List.of(outer, group), view.getStreamList());
        assertEquals(List.of(stream), outer.waveforms);
        assertEquals(generators, stream.waveforms);
        view.setGroupExpanded(stream, false);
        view.setGroupExpanded(stream, true);
        assertEquals(generators, stream.waveforms);
        view.ungroupTracks(group);
        assertEquals(List.of(outer, group.waveforms.get(0), group.waveforms.get(1)), view.getStreamList());
        assertEquals(generators, stream.waveforms);
    }

    @Test
    public void draggingSeveralVectorBitsIntoAGroupKeepsAllSourceBits() {
        var source = new BitVectorExpansionTest.Signal("bus", 3);
        TrackEntry bus = new TrackEntry(source, null);
        bus.setExpanded(true);
        TrackEntry anchor = new TrackEntry(new EmptyWaveform("anchor"), null);
        TrackEntry destination = TrackEntry.group("destination", List.of(anchor), null);
        view.getStreamList().addAll(List.of(bus, destination));
        view.update();
        var bits = List.copyOf(bus.waveforms);
        moveTracks(List.of(bits.get(0), bits.get(2)), dropLocation(anchor.vOffset));
        assertEquals(bits, bus.waveforms);
        assertEquals(3, destination.waveforms.size());
        for (int i = 0; i < 2; i++) {
            TrackEntry original = bits.get(i == 0 ? 0 : 2);
            TrackEntry copy = destination.waveforms.get(i);
            assertNotSame(original, copy);
            assertSame(original.waveform, copy.waveform);
        }
        assertSame(anchor, destination.waveforms.get(2));
    }

    @Test
    public void reorderingBitsWithinTheirVectorMovesTheOriginalEntries() {
        var source = new BitVectorExpansionTest.Signal("bus", 3);
        TrackEntry bus = new TrackEntry(source, null);
        bus.setExpanded(true);
        view.getStreamList().add(bus);
        view.update();
        var bits = List.copyOf(bus.waveforms);
        moveTracks(List.of(bits.get(2)), dropLocation(bits.get(0).vOffset));
        assertEquals(List.of(bits.get(2), bits.get(0), bits.get(1)), bus.waveforms);
        assertSame(bits.get(2), bus.waveforms.get(0));
        assertEquals(List.of(bus), view.getStreamList());
    }

    @Test
    public void groupingExpandedBitsKeepsTheVectorIntactAndSelectsTheNewGroup() {
        var source = new BitVectorExpansionTest.Signal("bus", 3);
        TrackEntry bus = new TrackEntry(source, null);
        bus.setExpanded(true);
        view.getStreamList().add(bus);
        view.update();
        var bits = List.copyOf(bus.waveforms);
        view.setSelection(new StructuredSelection(List.of(bits.get(2), bits.get(0))));
        TrackEntry group = view.groupSelectedTracks("bits");
        assertNotNull(group);
        assertEquals(List.of(bus, group), view.getStreamList());
        assertEquals(bits, bus.waveforms);
        assertSame(group, ((StructuredSelection) view.getSelection()).getFirstElement());
        assertSame(bits.get(0).waveform, group.waveforms.get(0).waveform);
        assertSame(bits.get(2).waveform, group.waveforms.get(1).waveform);
        assertNotSame(bits.get(0), group.waveforms.get(0));
        assertNotSame(bits.get(2), group.waveforms.get(1));
        view.setGroupExpanded(bus, false);
        view.setGroupExpanded(bus, true);
        assertEquals(bits, bus.waveforms);
        view.ungroupTracks(group);
        assertEquals(bits, bus.waveforms);
        assertEquals(List.of(bus, group.waveforms.get(0), group.waveforms.get(1)), view.getStreamList());
    }

    private Point origin() {
        try { return (Point) canvas.getClass().getMethod("getOrigin").invoke(canvas); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void setCanvasOrigin(int y) {
        try { canvas.getClass().getMethod("setOrigin", int.class, int.class).invoke(canvas, origin().x, y); }
        catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void assertAligned() {
        int y = canvas.getVerticalBar().getSelection();
        assertEquals("Canvas transform must agree with scrollbar", -y, origin().y);
        assertEquals("Name pane", y, names.getOrigin().y);
        assertEquals("Value pane", y, values.getOrigin().y);
    }

    private void scrollToBottom() {
        canvas.getVerticalBar().setSelection(canvas.getVerticalBar().getMaximum());
        canvas.getVerticalBar().notifyListeners(SWT.Selection, new Event());
        drainEvents();
        assertTrue(canvas.getVerticalBar().getSelection() > 0);
        assertAligned();
    }

    @Test
    public void pendingTrackUpdatesAreSafeAfterDisposal() {
        view.getStreamList().addAll(tracks(80));
        shell.dispose();
        drainEvents();
    }

    @Test
    public void collapsingLargeGroupResetsAllOriginsWhenContentFits() {
        TrackEntry group = TrackEntry.group("group", tracks(80), null);
        view.getStreamList().add(group);
        view.update(); drainEvents(); scrollToBottom();
        view.setGroupExpanded(group, false);
        assertAligned();
        drainEvents(); assertAligned();
        assertEquals(0, origin().y);
        assertFalse(canvas.getVerticalBar().getEnabled());
        view.setGroupExpanded(group, true);
        drainEvents(); scrollToBottom();
        view.setSelection(new StructuredSelection(group));
        drainEvents(); assertAligned();
        assertEquals("Revealing first track must not create a positive origin", 0, origin().y);
    }

    @Test
    public void deletingTracksAndThenLastTrackKeepsAllOriginsAtZero() {
        List<TrackEntry> tracks = tracks(80);
        view.getStreamList().addAll(tracks);
        view.update(); drainEvents(); scrollToBottom();
        view.setSelection(new StructuredSelection(tracks.subList(1, tracks.size())));
        view.deleteSelectedTracks();
        assertAligned();
        drainEvents(); assertAligned(); assertEquals(0, origin().y);
        view.setSelection(new StructuredSelection(tracks.get(0)));
        view.deleteSelectedTracks();
        assertAligned();
        drainEvents(); assertAligned(); assertEquals(0, origin().y);
        assertTrue(view.getStreamList().isEmpty());
    }

    @Test
    public void allScrollSourcesAndDifferentViewportHeightsStaySynchronized() {
        view.getStreamList().addAll(tracks(80));
        view.update(); drainEvents(); scrollToBottom();
        names.setSize(names.getSize().x, names.getSize().y - 45);
        drainEvents(); assertAligned();
        int maximum = canvas.getVerticalBar().getMaximum() - canvas.getVerticalBar().getThumb();
        assertEquals(maximum, names.getVerticalBar().getMaximum() - names.getVerticalBar().getThumb());
        assertEquals(maximum, values.getVerticalBar().getMaximum() - values.getVerticalBar().getThumb());
        names.getVerticalBar().setSelection(300);
        names.getVerticalBar().notifyListeners(SWT.Selection, new Event());
        drainEvents(); assertAligned(); assertEquals(300, canvas.getVerticalBar().getSelection());
        values.getVerticalBar().setSelection(150);
        values.getVerticalBar().notifyListeners(SWT.Selection, new Event());
        drainEvents(); assertAligned(); assertEquals(150, canvas.getVerticalBar().getSelection());
        // Programmatic changes do not emit a scrollbar Selection event.
        values.setOrigin(values.getOrigin().x, 220);
        drainEvents(); assertAligned(); assertEquals(220, canvas.getVerticalBar().getSelection());
        setCanvasOrigin(20);
        drainEvents(); assertAligned(); assertEquals(0, origin().y);
        shell.setSize(1000, 900);
        shell.layout(true, true);
        drainEvents(); assertAligned();
    }

    private static com.minres.scviewer.database.tx.ITx relationTransaction(long id,
            GeneratorExpansionTest.Waveform stream, GeneratorExpansionTest.Waveform generator,
            List<com.minres.scviewer.database.tx.ITxRelation> incoming,
            List<com.minres.scviewer.database.tx.ITxRelation> outgoing) {
        return (com.minres.scviewer.database.tx.ITx) java.lang.reflect.Proxy.newProxyInstance(
                WaveformScrollTest.class.getClassLoader(), new Class<?>[] {com.minres.scviewer.database.tx.ITx.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                    case "getId": return id;
                    case "equals": return proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return "transaction " + id;
                    case "getStream": return stream;
                    case "getGenerator": return generator;
                    case "getBeginTime": return id * 10000000L;
                    case "getEndTime": return id * 10000000L + 5000000;
                    case "getAttributes": return List.of();
                    case "getIncomingRelations": return incoming;
                    case "getOutgoingRelations": return outgoing;
                    default: throw new AssertionError("Unexpected transaction access: " + method.getName());
                    }
                });
    }

    private static com.minres.scviewer.database.tx.ITxEvent relationEvent(
            com.minres.scviewer.database.tx.ITx transaction, int row) {
        return (com.minres.scviewer.database.tx.ITxEvent) java.lang.reflect.Proxy.newProxyInstance(
                WaveformScrollTest.class.getClassLoader(), new Class<?>[] {com.minres.scviewer.database.tx.ITxEvent.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                    case "getTransaction": return transaction;
                    case "getRowIndex": return row;
                    case "getTime": return transaction.getBeginTime();
                    case "getKind": return com.minres.scviewer.database.EventKind.BEGIN;
                    default: throw new AssertionError("Unexpected event access: " + method.getName());
                    }
                });
    }

    private static class RelationRecording {
        final GeneratorExpansionTest.Waveform source = new GeneratorExpansionTest.Waveform("source",
                com.minres.scviewer.database.WaveformType.STREAM);
        final GeneratorExpansionTest.Waveform target;
        final GeneratorExpansionTest.Waveform generator = new GeneratorExpansionTest.Waveform("generator",
                com.minres.scviewer.database.WaveformType.GENERATOR) {
            @Override public int getRowCount() { return 2; }
        };
        final List<com.minres.scviewer.database.tx.ITxRelation> outgoing = new ArrayList<>(), incoming = new ArrayList<>();
        final com.minres.scviewer.database.tx.ITx sourceTx = relationTransaction(1, source, source.generator("sourceGen"), List.of(), outgoing);
        final com.minres.scviewer.database.tx.ITx targetTx;

        RelationRecording(java.util.concurrent.CountDownLatch loading, java.util.concurrent.CountDownLatch release) {
            target = new GeneratorExpansionTest.Waveform("target", com.minres.scviewer.database.WaveformType.STREAM) {
                @Override public int getRowCount() { return 3; }
                @Override public com.minres.scviewer.database.IEventList getEvents() {
                    assertNull("Recording I/O must stay off the UI thread", Display.getCurrent());
                    if (loading != null) {
                        loading.countDown();
                        try { assertTrue("Load was not released", release.await(30, java.util.concurrent.TimeUnit.SECONDS)); }
                        catch (InterruptedException e) { throw new AssertionError(e); }
                    }
                    return events;
                }
            };
            generator.parent = target;
            target.children.add(generator);
            targetTx = relationTransaction(2, target, generator, incoming, List.of());
            // Relations may return another wrapper for the same recorded transaction.
            var eventTx = relationTransaction(2, target, generator, incoming, List.of());
            source.events.put(sourceTx.getBeginTime(), relationEvent(sourceTx, 0));
            target.events.put(eventTx.getBeginTime(), relationEvent(eventTx, 2));
            generator.events.put(eventTx.getBeginTime(), relationEvent(eventTx, 1));
            var relation = (com.minres.scviewer.database.tx.ITxRelation) java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {com.minres.scviewer.database.tx.ITxRelation.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                        case "getSource": return sourceTx;
                        case "getTarget": return targetTx;
                        case "getRelationType": return IWaveformView.NEXT_PREV_IN_STREAM;
                        default: throw new AssertionError(method.getName());
                        }
                    });
            outgoing.add(relation); incoming.add(relation);
        }
    }

    private Object field(Object instance, String name) {
        try {
            var field = instance.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(instance);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private List<org.eclipse.swt.graphics.Rectangle> arrowBounds(String direction) {
        Object arrows = field(canvas, "arrowPainter");
        try {
            var calculate = arrows.getClass().getDeclaredMethod("calculateGeometries");
            calculate.setAccessible(true); calculate.invoke(arrows);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        return ((List<?>) field(arrows, direction)).stream()
                .map(link -> (org.eclipse.swt.graphics.Rectangle) field(link, "rectangle")).toList();
    }

    private List<Integer> arrowRows(String direction) {
        return arrowBounds(direction).stream().map(rectangle -> rectangle.y).sorted().toList();
    }

    @Test
    public void relationArrowsReachAllCopiesAndGeneratorRowsAndKeepTheSelectedSourceOccurrence() throws Exception {
        RelationRecording recording = new RelationRecording(null, null);
        TrackEntry source = view.addWaveform(recording.source, -1);
        TrackEntry sourceCopy = view.addWaveform(recording.source, -1);
        TrackEntry target = view.addWaveform(recording.target, -1);
        TrackEntry targetCopy = view.addWaveform(recording.target, -1);
        target.setExpanded(true);
        TrackEntry generator = target.waveforms.get(0);
        TrackEntry generatorCopy = new TrackEntry(recording.generator, null);
        TrackEntry group = TrackEntry.group("copies", List.of(generatorCopy), null);
        group.setExpanded(true);
        view.getStreamList().add(group);
        view.setMaxTime(100000000L);
        view.update();
        view.setSelection(com.minres.scviewer.database.ui.WaveformSelection.of(recording.sourceTx, sourceCopy));
        waitUntil(() -> arrowBounds("oRect").size() == 4);
        int ruler = (int) field(canvas, "rulerHeight");
        assertEquals(java.util.stream.Stream.of(target.vOffset + 40, targetCopy.vOffset + 40,
                generator.vOffset + 20, generatorCopy.vOffset + 20).map(y -> y + ruler).sorted().toList(), arrowRows("oRect"));
        var selected = (org.eclipse.swt.graphics.Rectangle) field(field(canvas, "arrowPainter"), "txRectangle");
        assertEquals(ruler + sourceCopy.vOffset, selected.y);

        group.setExpanded(false); view.update();
        waitUntil(() -> arrowBounds("oRect").size() == 3);
        target.setExpanded(false); view.update();
        waitUntil(() -> arrowBounds("oRect").size() == 2);
        view.setSelection(com.minres.scviewer.database.ui.WaveformSelection.of(recording.targetTx, targetCopy));
        waitUntil(() -> arrowBounds("iRect").size() == 2);
        assertEquals(List.of(ruler + source.vOffset, ruler + sourceCopy.vOffset), arrowRows("iRect"));
        selected = (org.eclipse.swt.graphics.Rectangle) field(field(canvas, "arrowPainter"), "txRectangle");
        assertEquals(ruler + targetCopy.vOffset + 40, selected.y);
    }

    @Test
    public void relationArrowsWaitForEndpointDataInsteadOfGuessingRowZero() throws Exception {
        var loading = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        RelationRecording recording = new RelationRecording(loading, release);
        try {
            TrackEntry source = view.addWaveform(recording.source, -1);
            TrackEntry target = view.addWaveform(recording.target, -1);
            view.setMaxTime(100000000L);
            view.update();
            view.setSelection(com.minres.scviewer.database.ui.WaveformSelection.of(recording.sourceTx, source));
            var details = (com.minres.scviewer.database.ui.AsyncTransactionData) field(canvas, "transactionData");
            waitUntil(() -> {
                // The test shell is hidden: explicitly drive geometry as a paint would.
                assertTrue(arrowBounds("oRect").isEmpty());
                return loading.getCount() == 0 && details.isReady(recording.sourceTx)
                        && field(field(canvas, "arrowPainter"), "txRectangle") != null;
            });
            assertTrue(arrowBounds("oRect").isEmpty());
            release.countDown();
            waitUntil(() -> arrowBounds("oRect").size() == 1);
            assertEquals((int) field(canvas, "rulerHeight") + target.vOffset + 40, arrowBounds("oRect").get(0).y);
        } finally { release.countDown(); }
    }


    private String rulerTime(long time) {
        try {
            var format = canvas.getClass().getDeclaredMethod("formatRulerTime", long.class);
            format.setAccessible(true);
            return (String) format.invoke(canvas, time);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void selectRulerUnit(org.eclipse.swt.widgets.Menu menu, int index) {
        for (var item : menu.getItems()) item.setSelection(false);
        menu.getItem(index).setSelection(true);
        menu.getItem(index).notifyListeners(SWT.Selection, new Event());
    }

    @Test public void rulerMenuSelectsFixedUnitsWithoutChangingZoomCursorOrStatusFormatting() {
        var menu = (org.eclipse.swt.widgets.Menu) field(canvas, "rulerMenu");
        assertEquals(List.of("Auto", "fs", "ps", "ns", "us", "ms", "s"),
                java.util.Arrays.stream(menu.getItems()).map(org.eclipse.swt.widgets.MenuItem::getText).toList());
        var zoom = view.getWaveformZoom();
        long cursor = view.getCursorTime();
        long scale = zoom.getScale();
        long baseline = zoom.getMinVisibleTime();
        String status = zoom.timeToString(1500000L);
        assertEquals(status, rulerTime(1500000L));
        String[] expected = {"1500000fs", "1500ps", "1.5ns", "0.0015us", "0.0000015ms", "0.0000000015s"};
        for (int unit = 0; unit < expected.length; unit++) {
            selectRulerUnit(menu, unit + 1);
            assertEquals(expected[unit], rulerTime(1500000L));
            assertEquals(cursor, view.getCursorTime());
            assertEquals(scale, zoom.getScale());
            assertEquals(baseline, zoom.getMinVisibleTime());
            assertEquals(status, zoom.timeToString(1500000L));
        }
        assertEquals("0.000000000000001s", rulerTime(1L));
        view.setMaxTime(100000000000L);
        zoom.setScale(scale * 10);
        assertEquals("0.0000000015s", rulerTime(1500000L));
        selectRulerUnit(menu, 0);
        assertEquals(zoom.timeToString(1500000L), rulerTime(1500000L));
    }

    @Test public void rulerContextMenuDoesNotReplaceTheWaveformContextMenuAndIsDisposedWithTheView() {
        var standard = new org.eclipse.swt.widgets.Menu(canvas);
        canvas.setMenu(standard);
        var ruler = (org.eclipse.swt.widgets.Menu) field(canvas, "rulerMenu");
        Point screen = canvas.toDisplay(20, 10);
        Event event = new Event(); event.x = screen.x; event.y = screen.y; event.doit = true;
        canvas.notifyListeners(SWT.MenuDetect, event);
        assertFalse("Ruler clicks suppress the track popup", event.doit);
        assertSame(standard, canvas.getMenu());
        assertTrue(ruler.getItem(0).getSelection());
        ruler.setVisible(false);
        screen = canvas.toDisplay(20, (int) field(canvas, "rulerHeight") + 10);
        event = new Event(); event.x = screen.x; event.y = screen.y; event.doit = true;
        canvas.notifyListeners(SWT.MenuDetect, event);
        assertTrue("Track clicks retain their usual context menu", event.doit);
        assertSame(standard, canvas.getMenu());
        shell.dispose();
        assertTrue(ruler.isDisposed());
        standard.dispose();
    }

}
