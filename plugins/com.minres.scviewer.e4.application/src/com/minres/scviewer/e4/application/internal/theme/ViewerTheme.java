/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.theme;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.jface.resource.StringConverter;
import org.eclipse.swt.graphics.RGB;

import com.minres.scviewer.database.ui.WaveformColors;

/** Theme palettes contain values only; SWT resources belong to individual viewers. */
public enum ViewerTheme {
    LIGHT("com.minres.scviewer.theme.light", "Light"),
    DARK("com.minres.scviewer.theme.dark", "Dark"),
    CLASSIC("com.minres.scviewer.theme.classic", "Classic");

    public final String id;
    public final String label;
    ViewerTheme(String id, String label) { this.id = id; this.label = label; }

    public static ViewerTheme fromId(String id) {
        for (ViewerTheme theme : values()) if (theme.id.equals(id)) return theme;
        return LIGHT;
    }

    public RGB color(WaveformColors role) {
        if (this == CLASSIC) return classicColor(role);
        boolean dark = this == DARK;
        int value = switch (role) {
        case TRACK_BG_EVEN -> dark ? 0x171b22 : 0xf8fafc;
        case TRACK_BG_ODD -> dark ? 0x202630 : 0xeef2f6;
        case TRACK_BG_HIGHLITE -> dark ? 0x304766 : 0xdbeafe;
        case LINE, TX_BORDER -> dark ? 0x94a3b8 : 0x475569;
        case LINE_HIGHLITE -> dark ? 0x7dd3fc : 0x005a9e;
        case SIGNAL0, SIGNAL1, SIGNAL_CHANGE -> dark ? 0x5ed798 : 0x087f45;
        case SIGNALZ, SIGNAL_REAL -> dark ? 0xfacc67 : 0x8a5b00;
        case SIGNALX, SIGNAL_NAN -> dark ? 0xff7f87 : 0xb42332;
        case SIGNALU -> dark ? 0xc4b5fd : 0x7145ad;
        case SIGNAL_TEXT -> dark ? 0xe2e8f0 : 0x1e293b;
        case TX_BG -> dark ? 0x347459 : 0xc0e8d3;
        case TX_BG_HIGHLITE -> dark ? 0x57977a : 0x6fc69a;
        case CURSOR -> dark ? 0xff7f87 : 0xb42332;
        case CURSOR_DRAG -> dark ? 0x94a3b8 : 0x64748b;
        case CURSOR_TEXT, MARKER_TEXT -> 0xffffff;
        case MARKER -> dark ? 0x657c9b : 0x475569;
        case REL_ARROW -> dark ? 0xc4b5fd : 0x7950ac;
        case REL_ARROW_HIGHLITE -> dark ? 0xf0abfc : 0xb00075;
        case SEPARATOR -> dark ? 0x94a3b8 : 0x64748b;
        };
        return new RGB((value >> 16) & 255, (value >> 8) & 255, value & 255);
    }

    private RGB classicColor(WaveformColors role) {
        int value = switch (role) {
        case LINE, TX_BORDER, SIGNAL_NAN, CURSOR -> 0xff0000;
        case LINE_HIGHLITE -> 0x00ffff;
        case TRACK_BG_EVEN -> 0x000000;
        case TRACK_BG_ODD -> 0x282828;
        case TRACK_BG_HIGHLITE -> 0x282850;
        case TX_BG, SIGNAL0, SIGNAL1, SIGNAL_CHANGE -> 0x00ff00;
        case TX_BG_HIGHLITE -> 0x008000;
        case SIGNALZ -> 0x808000;
        case SIGNALX -> 0xff3333;
        case SIGNALU, SIGNAL_REAL -> 0xffff00;
        case SIGNAL_TEXT, CURSOR_TEXT, MARKER_TEXT -> 0xffffff;
        case CURSOR_DRAG -> 0xc0c0c0;
        case MARKER -> 0x808080;
        case REL_ARROW -> 0xff00ff;
        case REL_ARROW_HIGHLITE -> 0xff80ff;
        case SEPARATOR -> 0x800000;
        };
        return new RGB((value >> 16) & 255, (value >> 8) & 255, value & 255);
    }

    public RGB controlBackground() {
        return this == CLASSIC ? new RGB(246, 245, 244) : color(WaveformColors.TRACK_BG_EVEN);
    }

    public RGB controlForeground() {
        return this == CLASSIC ? new RGB(0, 0, 0) : color(WaveformColors.SIGNAL_TEXT);
    }

    public RGB headerBackground() {
        return this == CLASSIC ? controlBackground() : color(WaveformColors.TRACK_BG_ODD);
    }

    public void applyDefaults(IEclipsePreferences defaults) {
        for (WaveformColors role : WaveformColors.values())
            defaults.put(role.name() + "_COLOR", StringConverter.asString(color(role)));
    }
}
