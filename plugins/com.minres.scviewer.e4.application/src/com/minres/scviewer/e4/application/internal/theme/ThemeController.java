/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.theme;

import org.eclipse.core.runtime.preferences.DefaultScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.IEclipsePreferences.IPreferenceChangeListener;
import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.e4.ui.css.swt.theme.ITheme;
import org.eclipse.e4.ui.css.swt.theme.IThemeEngine;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.osgi.service.event.EventHandler;
import org.osgi.service.prefs.BackingStoreException;

import com.minres.scviewer.database.ui.UiDispatch;
import com.minres.scviewer.e4.application.preferences.PreferenceConstants;

/** Synchronizes the persisted selection, Eclipse CSS, and colour preference defaults. */
public final class ThemeController implements AutoCloseable {
    private final IEclipsePreferences preferences;
    private final IThemeEngine engine;
    private final Display display;
    private final IEventBroker broker;
    private final IPreferenceChangeListener preferenceListener;
    private final EventHandler themeListener;
    private boolean closed;
    private boolean applying;

    public ThemeController(IEclipsePreferences preferences, IThemeEngine engine, Display display, IEventBroker broker) {
        this.preferences = preferences;
        this.engine = engine;
        this.display = display;
        this.broker = broker;
        preferenceListener = event -> {
            if (PreferenceConstants.THEME.equals(event.getKey()))
                UiDispatch.async(display, () -> { if (!closed) apply(); });
        };
        themeListener = event -> {
            if (applying || event.getProperty(IThemeEngine.Events.THEME_ENGINE) != engine) return;
            Object selected = event.getProperty(IThemeEngine.Events.THEME);
            if (selected instanceof ITheme theme && isViewerTheme(theme.getId())) {
                String previousPreference = preferences.get(PreferenceConstants.THEME, ViewerTheme.LIGHT.id);
                UiDispatch.async(display, () -> {
                    if (closed || engine.getActiveTheme() == null
                            || !theme.getId().equals(engine.getActiveTheme().getId())
                            || !previousPreference.equals(preferences.get(PreferenceConstants.THEME, ViewerTheme.LIGHT.id))) return;
                    preferences.put(PreferenceConstants.THEME, theme.getId());
                    apply();
                });
            }
        };
        preferences.addPreferenceChangeListener(preferenceListener);
        broker.subscribe(IThemeEngine.Events.THEME_CHANGED, themeListener);
        display.disposeExec(this::close);
        apply();
    }

    public static boolean isViewerTheme(String id) {
        return java.util.Arrays.stream(ViewerTheme.values()).anyMatch(theme -> theme.id.equals(id));
    }

    private void apply() {
        ViewerTheme theme = ViewerTheme.fromId(preferences.get(PreferenceConstants.THEME, ViewerTheme.LIGHT.id));
        theme.applyDefaults(DefaultScope.INSTANCE.getNode(PreferenceConstants.PREFERENCES_SCOPE));
        if (engine.getActiveTheme() == null || !theme.id.equals(engine.getActiveTheme().getId())) {
            applying = true;
            try { engine.setTheme(theme.id, true); }
            finally { applying = false; }
        }
        for (var shell : display.getShells()) {
            shell.reskin(SWT.ALL);
            restyle(shell);
            shell.layout(true, true);
            refreshTabImages(shell);
            shell.redraw();
        }
        try { preferences.flush(); }
        catch (BackingStoreException e) { org.eclipse.core.runtime.Platform.getLog(ThemeController.class).error("Cannot save theme preference", e); }
    }

    private void restyle(Control control) {
        // e4's recursive CSS traversal visits only the active CTabFolder contents.
        // Walk SWT controls explicitly so inactive pages and open dialogs also update.
        engine.applyStyles(control, false);
        if (control instanceof Composite composite)
            for (Control child : composite.getChildren()) restyle(child);
        if (control instanceof CTabFolder tabs)
            for (var item : tabs.getItems()) engine.applyStyles(item, false);
    }

    private void refreshTabImages(Composite parent) {
        for (Control child : parent.getChildren())
            if (child instanceof Composite composite) refreshTabImages(composite);
        if (parent instanceof CTabFolder tabs) {
            // SWT caches trim toolbar backgrounds and min/max/chevron images.
            // Reassign after CSS and layout finish: redraw/reskin alone reuse them.
            tabs.setBackground(tabs.getBackground());
            tabs.setForeground(tabs.getForeground());
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        preferences.removePreferenceChangeListener(preferenceListener);
        broker.unsubscribe(themeListener);
    }
}
