/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.elements;

import static org.junit.Assert.*;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.e4.ui.model.application.MApplicationFactory;
import org.eclipse.e4.ui.model.application.commands.MCommandsFactory;
import org.eclipse.e4.ui.model.application.ui.basic.MBasicFactory;
import org.eclipse.e4.ui.model.application.ui.menu.MHandledMenuItem;
import org.eclipse.e4.ui.model.application.ui.menu.MMenuElement;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.e4.ui.workbench.modeling.EPartService;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.junit.Test;

import com.minres.scviewer.database.EmptyWaveform;
import com.minres.scviewer.database.IEventList;
import com.minres.scviewer.database.WaveformType;
import com.minres.scviewer.database.ui.TrackEntry;
import com.minres.scviewer.database.ui.TrackEntry.ValueDisplay;
import com.minres.scviewer.database.ui.TrackEntry.WaveDisplay;
import com.minres.scviewer.e4.application.handlers.ChangeValueDisplay;
import com.minres.scviewer.e4.application.handlers.ChangeWaveformDisplay;
import com.minres.scviewer.e4.application.parts.WaveformViewer;

public class RealSignalMenuTest {
    private static class Viewer extends WaveformViewer {
        ISelection selection;
        @Override public ISelection getSelection() { return selection; }
        @Override public void update() { }
    }

    private TrackEntry signal(boolean real, int width) {
        return new TrackEntry(new EmptyWaveform(real ? "real" : "bits") {
            @Override public WaveformType getType() { return WaveformType.SIGNAL; }
            @Override public boolean isBitVector() { return !real; }
            @Override public int getWidth() { return width; }
            @Override public IEventList getEvents() { throw new AssertionError("Opening a menu must not load events"); }
        }, null);
    }

    private List<MHandledMenuItem> menu(Viewer viewer) {
        var contribution = new WaveformPopupMenuContribution();
        contribution.activePart = MBasicFactory.INSTANCE.createPart();
        contribution.activePart.setObject(viewer);
        var application = MApplicationFactory.INSTANCE.createApplication();
        for (String id : List.of("changevaluedisplay", "changewavedisplay")) {
            var command = MCommandsFactory.INSTANCE.createCommand();
            command.setElementId("com.minres.scviewer.e4.application.command." + id);
            application.getCommands().add(command);
        }
        EModelService model = (EModelService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{EModelService.class}, (proxy, method, args) -> application.getCommands().stream()
                        .filter(command -> command.getElementId().equals(args[1])).toList());
        var items = new ArrayList<MMenuElement>();
        contribution.aboutToShow(items, application, model);
        assertEquals(!items.isEmpty(), contribution.evaluate());
        return items.stream().filter(MHandledMenuItem.class::isInstance).map(MHandledMenuItem.class::cast).toList();
    }

    @Test public void realSignalsOfferNumberTimeValuesAndBothAnalogModesWithoutLoadingEvents() {
        Viewer viewer = new Viewer();
        for (int width : new int[]{0, 1, 64}) {
            TrackEntry real = signal(true, width);
            viewer.selection = new StructuredSelection(real);
            var items = menu(viewer);
            assertEquals(List.of("DEFAULT", "TIME", "VALUES", "STEP_WISE", "CONTINOUS"),
                    items.stream().map(item -> item.getParameters().get(0).getValue()).toList());
            assertTrue(items.stream().filter(item -> item.getParameters().get(0).getValue().equals("STEP_WISE"))
                    .findFirst().orElseThrow().isSelected());
            real.valueDisplay = ValueDisplay.TIME;
            real.waveDisplay = WaveDisplay.VALUES;
            assertEquals(List.of("TIME", "VALUES"), menu(viewer).stream().filter(MHandledMenuItem::isSelected)
                    .map(item -> item.getParameters().get(0).getValue()).toList());
        }
    }

    @Test public void bitVectorsKeepTheirRadixMenuAndScalarsAndSeparatorsHaveNoDisplayMenu() {
        Viewer viewer = new Viewer();
        viewer.selection = new StructuredSelection(signal(false, 8));
        assertEquals(List.of("BINARY", "DEFAULT", "UNSIGNED", "SIGNED", "DEFAULT", "STEP_WISE", "CONTINOUS"),
                menu(viewer).stream().map(item -> item.getParameters().get(0).getValue()).toList());
        for (var track : List.of(signal(false, 1), new TrackEntry(new EmptyWaveform(), null), new TrackEntry())) {
            viewer.selection = new StructuredSelection(track);
            assertTrue(menu(viewer).isEmpty());
        }
    }

    @Test public void mixedSelectionsChangeOnlyCompatibleTracks() {
        Viewer viewer = new Viewer();
        TrackEntry real = signal(true, 64), bits = signal(false, 8), scalar = signal(false, 1);
        TrackEntry separator = new TrackEntry(new EmptyWaveform(), null);
        viewer.selection = new StructuredSelection(List.of(real, bits, scalar, separator));
        var part = MBasicFactory.INSTANCE.createPart(); part.setObject(viewer);
        EPartService service = (EPartService) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{EPartService.class}, (proxy, method, args) -> part);
        new ChangeValueDisplay().execute("TIME", service);
        assertEquals(ValueDisplay.TIME, real.valueDisplay);
        for (var other : List.of(bits, scalar, separator)) assertEquals(ValueDisplay.DEFAULT, other.valueDisplay);
        new ChangeValueDisplay().execute("SIGNED", service);
        assertEquals(ValueDisplay.TIME, real.valueDisplay);
        assertEquals(ValueDisplay.SIGNED, bits.valueDisplay);
        new ChangeWaveformDisplay().execute("VALUES", service);
        assertEquals(WaveDisplay.VALUES, real.waveDisplay);
        assertEquals(WaveDisplay.DEFAULT, bits.waveDisplay);
        new ChangeWaveformDisplay().execute("CONTINOUS", service);
        assertEquals(WaveDisplay.CONTINOUS, real.waveDisplay);
        assertEquals(WaveDisplay.CONTINOUS, bits.waveDisplay);
        new ChangeWaveformDisplay().execute("DEFAULT", service);
        assertEquals("Rendering bit vectors must not change selected real traces", WaveDisplay.CONTINOUS, real.waveDisplay);
        assertEquals(WaveDisplay.DEFAULT, bits.waveDisplay);
        assertEquals(WaveDisplay.DEFAULT, scalar.waveDisplay);
        assertEquals(WaveDisplay.DEFAULT, separator.waveDisplay);
    }
}
