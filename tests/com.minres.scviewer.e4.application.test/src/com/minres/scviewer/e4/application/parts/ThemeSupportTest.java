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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.eclipse.core.runtime.preferences.DefaultScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.e4.ui.css.swt.engine.CSSSWTEngineImpl;
import org.eclipse.e4.ui.css.swt.theme.IThemeEngine;
import org.eclipse.e4.ui.css.swt.theme.IThemeManager;
import org.eclipse.jface.resource.StringConverter;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Tree;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.FrameworkUtil;
import org.osgi.service.event.Event;
import org.osgi.service.event.EventHandler;
import org.osgi.util.tracker.ServiceTracker;

import com.minres.scviewer.database.EmptyWaveform;
import com.minres.scviewer.database.ui.IWaveformView;
import com.minres.scviewer.database.ui.WaveformColors;
import com.minres.scviewer.database.ui.swt.WaveformViewFactory;
import com.minres.scviewer.e4.application.handlers.ThemeSetHandler;
import com.minres.scviewer.e4.application.internal.theme.ThemeController;
import com.minres.scviewer.e4.application.internal.theme.ViewerTheme;
import com.minres.scviewer.e4.application.internal.util.LoadingPanel;
import com.minres.scviewer.e4.application.preferences.PreferenceConstants;

public class ThemeSupportTest {
    private Display display;
    private Shell shell;
    private IEclipsePreferences preferences;
    private IThemeEngine engine;
    private CSSSWTEngineImpl css;
    private ServiceTracker<IThemeManager, IThemeManager> tracker;
    private final List<EventHandler> listeners = new ArrayList<>();
    private final List<Exception> cssErrors = new ArrayList<>();

    @Before public void createDisplay() throws Exception {
        assumeTrue("GTK integration tests require DISPLAY", !"gtk".equals(SWT.getPlatform())
                || System.getenv("DISPLAY") != null);
        display = new Display();
        shell = new Shell(display);
        preferences = InstanceScope.INSTANCE.getNode("scviewer-theme-test-" + UUID.randomUUID());
        var context = FrameworkUtil.getBundle(ThemeSupportTest.class).getBundleContext();
        tracker = new ServiceTracker<>(context, IThemeManager.class, null);
        tracker.open();
        IThemeManager manager = tracker.waitForService(5000);
        assertNotNull("Eclipse theme manager must be available", manager);
        engine = manager.getEngineForDisplay(display);
        css = new CSSSWTEngineImpl(display);
        css.setErrorHandler(cssErrors::add);
        engine.addCSSEngine(css);
    }

    @After public void cleanup() throws Exception {
        if (display == null) return;
        try {
            if (engine != null) {
                engine.setTheme(ViewerTheme.LIGHT.id, true);
                if (css != null) engine.removeCSSEngine(css);
            }
            if (css != null) css.dispose();
            if (tracker != null) tracker.close();
            if (preferences != null) preferences.removeNode();
            ViewerTheme.LIGHT.applyDefaults(DefaultScope.INSTANCE.getNode(PreferenceConstants.PREFERENCES_SCOPE));
            if (!shell.isDisposed()) shell.dispose();
        } finally { display.dispose(); }
    }

    private IEventBroker broker() {
        return (IEventBroker) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {IEventBroker.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("subscribe")) { listeners.add((EventHandler) args[1]); return true; }
                    if (method.getName().equals("unsubscribe")) return listeners.remove(args[0]);
                    return true;
                });
    }

    private void until(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            while (display.readAndDispatch()) { }
            assertTrue("Theme change did not reach the UI", System.nanoTime() < deadline);
            Thread.sleep(5);
        }
    }

    private void set(Object object, String name, Object value) throws Exception {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true); field.set(object, value);
    }

    @Test public void registeredThemesStyleNativeControlsAndSwitchWithoutRestart() {
        Label label = new Label(shell, SWT.NONE);
        Table table = new Table(shell, SWT.NONE);
        table.setHeaderVisible(true);
        Tree tree = new Tree(shell, SWT.NONE);
        var tabs = new org.eclipse.swt.custom.CTabFolder(shell, SWT.NONE);
        var tab = new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE);
        tab.setText("Waveforms");
        tabs.setSelection(tab);
        new org.eclipse.swt.widgets.Button(shell, SWT.PUSH).setText("Apply");
        new org.eclipse.swt.widgets.Text(shell, SWT.BORDER).setText("Filter");
        for (ViewerTheme theme : ViewerTheme.values()) {
            assertTrue(engine.getThemes().stream().anyMatch(t -> t.getId().equals(theme.id)));
            engine.setTheme(theme.id, false);
            engine.applyStyles(shell, true);
            if (theme == ViewerTheme.CLASSIC) {
                assertEquals(new RGB(0, 0, 0), label.getForeground().getRGB());
                assertEquals(new RGB(247, 247, 247), table.getBackground().getRGB());
                assertEquals(new RGB(247, 247, 247), tree.getBackground().getRGB());
                assertEquals(new RGB(238, 238, 238), tabs.getBackground().getRGB());
            } else {
                assertEquals(theme.color(WaveformColors.SIGNAL_TEXT), label.getForeground().getRGB());
                assertEquals(theme.color(WaveformColors.TRACK_BG_EVEN), table.getBackground().getRGB());
                assertEquals(theme.color(WaveformColors.TRACK_BG_EVEN), tree.getBackground().getRGB());
                assertEquals(theme.color(WaveformColors.TRACK_BG_ODD), tabs.getBackground().getRGB());
            }
        }
        assertTrue("Stylesheet errors: " + cssErrors, cssErrors.isEmpty());
    }

    @Test public void liveThemeChangesRefreshOpenWaveformsAndLoadingPanelsAndPersistSelection() throws Exception {
        WaveformViewer viewer = new WaveformViewer();
        LoadingPanel loading = new LoadingPanel(shell, "Loading files…");
        IWaveformView view = new WaveformViewFactory().createPanel(loading.content());
        var track = view.addWaveform(new EmptyWaveform("keep this track"), -1);
        view.update();
        set(viewer, "store", preferences);
        set(viewer, "waveformPane", view);
        set(viewer, "waveformLoading", loading);
        set(viewer, "myParent", shell);
        set(viewer, "uiDisplay", display);
        viewer.reactOnPrefsChange(preferences);
        try {
            try (var controller = new ThemeController(preferences, engine, display, broker())) {
                preferences.put(PreferenceConstants.THEME, ViewerTheme.DARK.id);
                until(() -> engine.getActiveTheme().getId().equals(ViewerTheme.DARK.id)
                        && view.getWaveformControl().getBackground().getRGB().equals(ViewerTheme.DARK.color(WaveformColors.TRACK_BG_EVEN)));
                assertSame(track, view.getStreamList().get(0));
                loading.setLoading(true);
                var messageField = LoadingPanel.class.getDeclaredField("message");
                messageField.setAccessible(true);
                var message = (org.eclipse.swt.widgets.Composite) messageField.get(loading);
                assertEquals(ViewerTheme.DARK.color(WaveformColors.TRACK_BG_ODD), message.getBackground().getRGB());
                shell.layout(true, true);
                assertEquals(ViewerTheme.DARK.color(WaveformColors.SIGNAL_TEXT), view.getNameControl().getForeground().getRGB());
                assertEquals(ViewerTheme.DARK.id, preferences.get(PreferenceConstants.THEME, ""));
                assertEquals(ViewerTheme.DARK.color(WaveformColors.SIGNAL1), StringConverter.asRGB(
                        DefaultScope.INSTANCE.getNode(PreferenceConstants.PREFERENCES_SCOPE).get("SIGNAL1_COLOR", "")));
                loading.setLoading(false);
                preferences.put(PreferenceConstants.THEME, ViewerTheme.CLASSIC.id);
                until(() -> engine.getActiveTheme().getId().equals(ViewerTheme.CLASSIC.id)
                        && view.getNameControl().getForeground().getRGB().equals(ViewerTheme.CLASSIC.controlForeground()));
                assertSame(track, view.getStreamList().get(0));
                assertEquals(ViewerTheme.CLASSIC.controlBackground(), message.getBackground().getRGB());
            }
            // A new controller uses the stored selection, without a model reset.
            engine.setTheme(ViewerTheme.LIGHT.id, false);
            try (var restored = new ThemeController(preferences, engine, display, broker())) {
                assertEquals(ViewerTheme.CLASSIC.id, engine.getActiveTheme().getId());
            }
            assertTrue(listeners.isEmpty());
            assertTrue("Stylesheet errors: " + cssErrors, cssErrors.isEmpty());
        } finally { viewer.closeDatabase(); }
    }

    @Test public void userOverridesSurviveSwitchingAndRemovingThemRestoresTheActivePalette() {
        RGB custom = new RGB(17, 33, 51);
        preferences.put("SIGNAL1_COLOR", StringConverter.asString(custom));
        preferences.putInt(PreferenceConstants.TRACK_HEIGHT, 41);
        preferences.put("TX_BG_COLOR", StringConverter.asString(custom));
        for (ViewerTheme theme : ViewerTheme.values()) {
            preferences.put(PreferenceConstants.THEME, theme.id);
            try (var style = new WaveformStyleProvider(preferences)) {
                assertEquals(custom, style.getColor(WaveformColors.SIGNAL1).getRGB());
                assertEquals(theme.color(WaveformColors.TRACK_BG_EVEN), style.getColor(WaveformColors.TRACK_BG_EVEN).getRGB());
                assertEquals(41, style.getTrackHeight());
                assertEquals(custom, style.computeColor("generator")[0].getRGB());
                assertArrayEquals(style.computeColor("generator"), style.computeColor("generator"));
            }
        }
        preferences.put(PreferenceConstants.THEME, ViewerTheme.DARK.id);
        preferences.remove("SIGNAL1_COLOR");
        try (var style = new WaveformStyleProvider(preferences)) {
            assertEquals(ViewerTheme.DARK.color(WaveformColors.SIGNAL1), style.getColor(WaveformColors.SIGNAL1).getRGB());
        }
    }

    @Test public void sharedColoursRemainValidUntilTheLastViewerReleasesThem() {
        preferences.put("SIGNAL1_COLOR", "17,33,51");
        var first = new WaveformStyleProvider(preferences);
        var second = new WaveformStyleProvider(preferences);
        var color = first.getColor(WaveformColors.SIGNAL1);
        try {
            assertSame(color, second.getColor(WaveformColors.SIGNAL1));
            first.close();
            assertFalse(color.isDisposed());
        } finally { first.close(); second.close(); }
        assertNull(org.eclipse.jface.resource.JFaceResources.getResources(display).find(
                org.eclipse.jface.resource.ColorDescriptor.createFrom(new RGB(17, 33, 51))));
        assertFalse(display.getSystemFont().isDisposed());
    }

    @Test public void externalThemeCommandsSynchronizeThePreferenceAndDetachOnClose() throws Exception {
        ThemeController controller = new ThemeController(preferences, engine, display, broker());
        try {
            new ThemeSetHandler().setTheme(ViewerTheme.DARK.id, engine);
            Event event = new Event(IThemeEngine.Events.THEME_CHANGED, Map.of(
                    IThemeEngine.Events.THEME_ENGINE, engine, IThemeEngine.Events.THEME, engine.getActiveTheme()));
            listeners.forEach(listener -> listener.handleEvent(event));
            until(() -> ViewerTheme.DARK.id.equals(preferences.get(PreferenceConstants.THEME, "")));
        } finally { controller.close(); }
        assertTrue(listeners.isEmpty());
        preferences.put(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
        while (display.readAndDispatch()) { }
        assertEquals(ViewerTheme.DARK.id, engine.getActiveTheme().getId());
    }

    @Test public void rapidChangesAndQueuedExternalEventsKeepTheMostRecentSelection() throws Exception {
        try (var controller = new ThemeController(preferences, engine, display, broker())) {
            preferences.put(PreferenceConstants.THEME, ViewerTheme.DARK.id);
            preferences.put(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
            preferences.put(PreferenceConstants.THEME, ViewerTheme.DARK.id);
            until(() -> ViewerTheme.DARK.id.equals(engine.getActiveTheme().getId()));
            Event old = new Event(IThemeEngine.Events.THEME_CHANGED, Map.of(
                    IThemeEngine.Events.THEME_ENGINE, engine, IThemeEngine.Events.THEME, engine.getActiveTheme()));
            listeners.forEach(listener -> listener.handleEvent(old));
            preferences.put(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
            until(() -> ViewerTheme.LIGHT.id.equals(engine.getActiveTheme().getId()));
            assertEquals(ViewerTheme.LIGHT.id, preferences.get(PreferenceConstants.THEME, ""));
        }
    }

    private double luminance(RGB rgb) {
        double[] channels = {rgb.red / 255.0, rgb.green / 255.0, rgb.blue / 255.0};
        for (int i = 0; i < channels.length; i++)
            channels[i] = channels[i] <= 0.04045 ? channels[i] / 12.92 : Math.pow((channels[i] + 0.055) / 1.055, 2.4);
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    @Test public void statusTextUsesTheActiveThemeAfterSwitchingAndUpdatingMessages() throws Exception {
        var heap = new com.minres.scviewer.e4.application.internal.status.HeapStatus(shell, preferences);
        var status = new org.eclipse.jface.action.StatusLineManager();
        var cursor = new com.minres.scviewer.e4.application.internal.status.StatusLineContributionItem("Cursor", true, 20);
        status.add(cursor);
        status.createControl(shell);
        var textColor = heap.getClass().getDeclaredField("textCol");
        textColor.setAccessible(true);
        var fillColor = heap.getClass().getDeclaredField("usedMemCol");
        fillColor.setAccessible(true);
        Object originalFill = fillColor.get(heap);
        try {
            for (ViewerTheme theme : List.of(ViewerTheme.DARK, ViewerTheme.CLASSIC, ViewerTheme.LIGHT,
                    ViewerTheme.DARK, ViewerTheme.LIGHT)) {
                engine.setTheme(theme.id, false);
                engine.applyStyles(shell, true);
                status.setMessage("Loading recording");
                cursor.setText("123 ns");
                assertEquals(theme.controlForeground(), status.getControl().getForeground().getRGB());
                for (var child : ((org.eclipse.swt.widgets.Composite) status.getControl()).getChildren())
                    if (child instanceof org.eclipse.swt.custom.CLabel)
                        assertEquals(theme.controlForeground(), child.getForeground().getRGB());
                assertEquals(theme.controlForeground(), heap.getForeground().getRGB());
                assertEquals(theme.controlForeground(), ((org.eclipse.swt.graphics.Color) textColor.get(heap)).getRGB());
                assertSame("Styling text must not replace the heap usage fill", originalFill, fillColor.get(heap));
            }
            assertTrue("Stylesheet errors: " + cssErrors, cssErrors.isEmpty());
        } finally { status.dispose(); heap.dispose(); }
    }

    @Test public void textHasReadableContrastOnNormalAndSelectedTrackBackgrounds() {
        for (ViewerTheme theme : ViewerTheme.values()) {
            for (WaveformColors role : WaveformColors.values()) assertNotNull(theme.color(role));
            for (WaveformColors background : List.of(WaveformColors.TRACK_BG_EVEN, WaveformColors.TRACK_BG_ODD,
                    WaveformColors.TRACK_BG_HIGHLITE)) {
                double text = luminance(theme.color(WaveformColors.SIGNAL_TEXT));
                double fill = luminance(theme.color(background));
                assertTrue(theme + " " + background + " needs a text contrast of at least 4.5:1",
                        (Math.max(text, fill) + 0.05) / (Math.min(text, fill) + 0.05) >= 4.5);
            }
        }
    }


    @Test public void classicRestoresTheOriginalWaveformAndTransactionColours() {
        preferences.put(PreferenceConstants.THEME, ViewerTheme.CLASSIC.id);
        var original = new com.minres.scviewer.database.ui.swt.DefaultWaveformStyleProvider();
        try (var style = new WaveformStyleProvider(preferences)) {
            for (WaveformColors role : WaveformColors.values())
                assertEquals(role.name(), original.getColor(role).getRGB(), style.getColor(role).getRGB());
            int[][] expected = {
                {170, 66, 37, 190, 66, 37},
                {96, 74, 110, 96, 74, 130},
                {133, 105, 128, 153, 105, 128},
                {0, 126, 135, 0, 126, 155},
                {243, 146, 75, 255, 146, 75},
                {206, 135, 163, 226, 135, 163},
                {124, 103, 74, 144, 103, 74},
                {194, 187, 169, 214, 187, 169},
                {104, 73, 71, 124, 73, 71},
                {75, 196, 213, 75, 196, 233},
                {206, 232, 229, 206, 252, 229},
                {169, 221, 199, 169, 241, 199},
                {100, 165, 197, 100, 165, 217},
                {150, 147, 178, 150, 147, 198},
                {200, 222, 182, 200, 242, 182},
                {147, 208, 197, 147, 228, 197},
            };
            for (int i = 0; i < expected.length; i++) {
                var pair = style.computeColor(Character.toString((char) (48 + i)));
                assertEquals(new RGB(expected[i][0], expected[i][1], expected[i][2]), pair[0].getRGB());
                assertEquals(new RGB(expected[i][3], expected[i][4], expected[i][5]), pair[1].getRGB());
            }
            assertEquals(new RGB(200, 0, 0), style.computeColor(null)[0].getRGB());
            assertEquals(new RGB(255, 0, 0), style.computeColor(null)[1].getRGB());
            assertTrue("another generator".hashCode() < 0);
            assertEquals(new RGB(expected[10][0], expected[10][1], expected[10][2]),
                    style.computeColor("another generator")[0].getRGB());
            String negative = "polygenelubricants"; // Integer.MIN_VALUE hash, historically palette entry zero.
            assertEquals(Integer.MIN_VALUE, negative.hashCode());
            assertEquals(new RGB(expected[0][0], expected[0][1], expected[0][2]), style.computeColor(negative)[0].getRGB());
            assertEquals(ViewerTheme.CLASSIC.controlBackground(), style.getControlBackground().getRGB());
            assertEquals(ViewerTheme.CLASSIC.controlForeground(), style.getControlForeground().getRGB());
            assertEquals(display.getSystemColor(SWT.COLOR_LIST_SELECTION), style.getSelectionBackground());
            assertEquals(display.getSystemColor(SWT.COLOR_LIST_SELECTION_TEXT), style.getSelectionForeground());
        }
    }

    @Test public void classicSelectionIsPersistedAndRestoresItsPaletteDefaults() throws Exception {
        assertTrue(ThemeController.isViewerTheme(ViewerTheme.CLASSIC.id));
        preferences.put(PreferenceConstants.THEME, ViewerTheme.CLASSIC.id);
        try (var controller = new ThemeController(preferences, engine, display, broker())) {
            assertEquals(ViewerTheme.CLASSIC.id, engine.getActiveTheme().getId());
            assertEquals(ViewerTheme.CLASSIC, ViewerTheme.fromId(preferences.get(PreferenceConstants.THEME, "")));
            assertEquals(new RGB(0, 255, 0), StringConverter.asRGB(DefaultScope.INSTANCE
                    .getNode(PreferenceConstants.PREFERENCES_SCOPE).get("SIGNAL1_COLOR", "")));
            assertEquals(new RGB(0, 0, 0), StringConverter.asRGB(DefaultScope.INSTANCE
                    .getNode(PreferenceConstants.PREFERENCES_SCOPE).get("TRACK_BG_EVEN_COLOR", "")));
        }
    }


    @Test public void switchingFromClassicUpdatesTheWorkbenchTabHeaderBackground() {
        var tabs = new org.eclipse.swt.custom.CTabFolder(shell, SWT.NONE);
        var selected = new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE);
        selected.setText("Selected");
        new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE).setText("Other");
        tabs.setSelection(selected);
        for (ViewerTheme theme : List.of(ViewerTheme.CLASSIC, ViewerTheme.DARK, ViewerTheme.CLASSIC, ViewerTheme.LIGHT)) {
            engine.setTheme(theme.id, false);
            var header = new java.util.concurrent.atomic.AtomicReference<RGB>();
            // e4 installs its own renderer; SWT's default renderer ignores this CSS property.
            tabs.setRenderer(new org.eclipse.e4.ui.workbench.renderers.swt.CTabRendering(tabs) {
                @Override public void setUnselectedTabsColor(org.eclipse.swt.graphics.Color[] colors, int[] percents) {
                    super.setUnselectedTabsColor(colors, percents);
                    header.set(colors == null ? null : colors[0].getRGB());
                }
            });
            engine.applyStyles(shell, true);
            RGB expected = theme == ViewerTheme.CLASSIC ? new RGB(238, 238, 238)
                    : theme.color(WaveformColors.TRACK_BG_ODD);
            assertEquals(theme + " must set the renderer's header background, not its text colour", expected, header.get());
        }
        assertTrue("Stylesheet errors: " + cssErrors, cssErrors.isEmpty());
    }


    @Test public void darkToClassicRefreshesOpenPreferencesAndOtherShells() throws Exception {
        var manager = new org.eclipse.jface.preference.PreferenceManager();
        var page = new com.minres.scviewer.e4.application.preferences.SCViewerPreferencesPage();
        var store = new org.eclipse.jface.preference.PreferenceStore();
        store.setDefault(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
        store.setDefault(PreferenceConstants.TRACK_HEIGHT, 30);
        page.setPreferenceStore(store);
        manager.addToRoot(new org.eclipse.jface.preference.PreferenceNode("scviewer", page));
        var dialog = new org.eclipse.jface.preference.PreferenceDialog(shell, manager);
        dialog.setBlockOnOpen(false);
        dialog.create();
        Shell other = new Shell(shell, SWT.DIALOG_TRIM);
        var composite = new org.eclipse.swt.widgets.Composite(other, SWT.NONE);
        var label = new Label(composite, SWT.NONE);
        label.setText("Other dialog");
        var text = new org.eclipse.swt.widgets.Text(composite, SWT.BORDER);
        text.setText("Input");
        var tabs = new org.eclipse.swt.custom.CTabFolder(other, SWT.NONE);
        var active = new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE);
        active.setControl(new org.eclipse.swt.widgets.Composite(tabs, SWT.NONE));
        var inactive = new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE);
        var hidden = new org.eclipse.swt.widgets.Composite(tabs, SWT.NONE);
        var hiddenTable = new Table(hidden, SWT.NONE);
        inactive.setControl(hidden);
        tabs.setSelection(active);
        preferences.put(PreferenceConstants.THEME, ViewerTheme.DARK.id);
        try (var controller = new ThemeController(preferences, engine, display, broker())) {
            dialog.open();
            while (display.readAndDispatch()) { }
            engine.applyStyles(other, true);
            assertEquals(ViewerTheme.DARK.color(WaveformColors.TRACK_BG_ODD), composite.getBackground().getRGB());
            assertEquals(ViewerTheme.DARK.color(WaveformColors.TRACK_BG_EVEN), dialog.getTreeViewer().getTree().getBackground().getRGB());
            assertEquals(ViewerTheme.DARK.color(WaveformColors.TRACK_BG_EVEN), hiddenTable.getBackground().getRGB());
            preferences.put(PreferenceConstants.THEME, ViewerTheme.CLASSIC.id);
            until(() -> engine.getActiveTheme().getId().equals(ViewerTheme.CLASSIC.id));
            // Let GTK's native-theme/settings events and deferred style updates finish.
            while (display.readAndDispatch()) { }
            assertEquals(ViewerTheme.CLASSIC.controlBackground(), composite.getBackground().getRGB());
            assertEquals(ViewerTheme.CLASSIC.controlBackground(), page.getControl().getBackground().getRGB());
            assertEquals(new RGB(247, 247, 247), dialog.getTreeViewer().getTree().getBackground().getRGB());
            assertEquals(new RGB(0, 0, 0), label.getForeground().getRGB());
            assertEquals(new RGB(255, 255, 255), text.getBackground().getRGB());
            assertEquals(new RGB(247, 247, 247), hiddenTable.getBackground().getRGB());
            assertSame(active, tabs.getSelection());
            assertTrue("Stylesheet errors: " + cssErrors, cssErrors.isEmpty());
        } finally { dialog.close(); other.dispose(); }
    }


    private org.eclipse.swt.widgets.ToolBar minMaxToolbar(org.eclipse.swt.custom.CTabFolder tabs) {
        return java.util.Arrays.stream(tabs.getChildren()).filter(org.eclipse.swt.widgets.ToolBar.class::isInstance)
                .map(org.eclipse.swt.widgets.ToolBar.class::cast).filter(bar -> bar.getItemCount() == 2)
                .findFirst().orElseThrow();
    }

    private void assertTrimColours(org.eclipse.swt.custom.CTabFolder tabs, ViewerTheme theme) {
        var bar = minMaxToolbar(tabs);
        RGB background = theme.color(WaveformColors.TRACK_BG_ODD);
        if (bar.getBackgroundImage() == null) {
            assertEquals(background, bar.getBackground().getRGB());
        } else {
            var image = bar.getBackgroundImage().getImageData();
            assertEquals(background, image.palette.getRGB(image.getPixel(image.width / 2, image.height / 2)));
        }
        for (var item : bar.getItems()) {
            assertNotNull(item.getImage());
            var image = item.getImage().getImageData();
            boolean glyphHasCurrentForeground = false;
            for (int y = 0; y < image.height; y++) {
                for (int x = 0; x < image.width; x++) {
                    int pixel = image.getPixel(x, y);
                    if (pixel == image.transparentPixel || image.getAlpha(x, y) == 0) continue;
                    if (image.palette.getRGB(pixel).equals(theme.controlForeground())) glyphHasCurrentForeground = true;
                }
            }
            assertTrue(theme + " trim glyph must use the current foreground", glyphHasCurrentForeground);
        }
    }

    @Test public void minimizeAndMaximizeButtonsRefreshWithoutResizingOrChangingViewState() throws Exception {
        shell.setLayout(new org.eclipse.swt.layout.FillLayout());
        shell.setSize(700, 400);
        var tabs = new org.eclipse.swt.custom.CTabFolder(shell, SWT.NONE);
        var tab = new org.eclipse.swt.custom.CTabItem(tabs, SWT.NONE);
        tab.setText("Waveform viewer");
        tabs.setSelection(tab);
        tabs.setMinimizeVisible(true);
        tabs.setMaximizeVisible(true);
        tabs.setMaximized(true);
        shell.open();
        preferences.put(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
        try (var controller = new ThemeController(preferences, engine, display, broker())) {
            while (display.readAndDispatch()) { }
            var size = tabs.getSize();
            assertTrimColours(tabs, ViewerTheme.LIGHT);
            for (ViewerTheme theme : List.of(ViewerTheme.DARK, ViewerTheme.LIGHT, ViewerTheme.DARK, ViewerTheme.LIGHT)) {
                preferences.put(PreferenceConstants.THEME, theme.id);
                until(() -> engine.getActiveTheme().getId().equals(theme.id));
                while (display.readAndDispatch()) { }
                assertTrimColours(tabs, theme);
                assertEquals("Theme switching must not resize the view", size, tabs.getSize());
                assertSame(tab, tabs.getSelection());
                assertTrue(tabs.getMaximized());
                assertFalse(tabs.getMinimized());
                assertEquals(2, minMaxToolbar(tabs).getItemCount());
            }
        }
    }

}
