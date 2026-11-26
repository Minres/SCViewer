/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.parts;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.swt.SWT;
import org.eclipse.jface.resource.ColorDescriptor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.resource.LocalResourceManager;
import org.eclipse.jface.resource.StringConverter;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;

import com.minres.scviewer.database.ui.IWaveformStyleProvider;
import com.minres.scviewer.database.ui.WaveformColors;
import com.minres.scviewer.e4.application.internal.theme.ViewerTheme;
import com.minres.scviewer.e4.application.preferences.PreferenceConstants;

/** A viewer-owned theme snapshot. Explicit user colours override the palette. */
public class WaveformStyleProvider implements IWaveformStyleProvider, AutoCloseable {
    private final LocalResourceManager resources;
    private final ViewerTheme theme;
    private final Display display;
    private final Color[] colors = new Color[WaveformColors.values().length];
    private final Color[][] transactionColors;
    private final Color controlBackground;
    private final Color controlForeground;
    private final Color headerBackground;
    private final Color transactionFill;
    private final Color transactionHighlight;
    private final Font nameFont;
    private final int trackHeight;
    private static final int[][] CLASSIC_TRANSACTION_COLORS = {
        {0xaa4225, 0xbe4225},
        {0x604a6e, 0x604a82},
        {0x856980, 0x996980},
        {0x007e87, 0x007e9b},
        {0xf3924b, 0xff924b},
        {0xce87a3, 0xe287a3},
        {0x7c674a, 0x90674a},
        {0xc2bba9, 0xd6bba9},
        {0x684947, 0x7c4947},
        {0x4bc4d5, 0x4bc4e9},
        {0xcee8e5, 0xcefce5},
        {0xa9ddc7, 0xa9f1c7},
        {0x64a5c5, 0x64a5d9},
        {0x9693b2, 0x9693c6},
        {0xc8deb6, 0xc8f2b6},
        {0x93d0c5, 0x93e4c5},
    };

    public WaveformStyleProvider(IEclipsePreferences store) {
        display = Display.getCurrent();
        resources = new LocalResourceManager(JFaceResources.getResources(display));
        theme = ViewerTheme.fromId(store.get(PreferenceConstants.THEME, ViewerTheme.LIGHT.id));
        for (WaveformColors role : WaveformColors.values()) {
            RGB rgb = StringConverter.asRGB(store.get(role.name() + "_COLOR", ""), theme.color(role));
            colors[role.ordinal()] = color(rgb);
        }
        controlBackground = theme == ViewerTheme.CLASSIC ? color(theme.controlBackground()) : colors[WaveformColors.TRACK_BG_EVEN.ordinal()];
        controlForeground = theme == ViewerTheme.CLASSIC ? color(theme.controlForeground()) : colors[WaveformColors.SIGNAL_TEXT.ordinal()];
        headerBackground = theme == ViewerTheme.CLASSIC ? controlBackground : colors[WaveformColors.TRACK_BG_ODD.ordinal()];
        transactionFill = store.get("TX_BG_COLOR", null) == null ? null : colors[WaveformColors.TX_BG.ordinal()];
        transactionHighlight = store.get("TX_BG_HIGHLITE_COLOR", null) == null ? null : colors[WaveformColors.TX_BG_HIGHLITE.ordinal()];
        trackHeight = Math.max(1, store.getInt(PreferenceConstants.TRACK_HEIGHT, 30));
        nameFont = display.getSystemFont();
        // Stable generator colours with separate palettes and visible selected fills.
        int[] palette = theme == ViewerTheme.DARK
                ? new int[] {0x377d72, 0x805f9e, 0x347898, 0x966539, 0x936276, 0x657c40, 0x676da0, 0x8f634e}
                : new int[] {0xa6dacd, 0xd5bde8, 0xa8d5eb, 0xf1cd9e, 0xe9bccd, 0xc9dda4, 0xbfc5ec, 0xe6c5ad};
        int count = theme == ViewerTheme.CLASSIC ? CLASSIC_TRANSACTION_COLORS.length : palette.length;
        transactionColors = new Color[count][2];
        for (int i = 0; i < count; i++) {
            if (theme == ViewerTheme.CLASSIC) {
                transactionColors[i][0] = color(rgb(CLASSIC_TRANSACTION_COLORS[i][0]));
                transactionColors[i][1] = color(rgb(CLASSIC_TRANSACTION_COLORS[i][1]));
            } else {
                RGB rgb = rgb(palette[i]);
                transactionColors[i][0] = color(rgb);
                transactionColors[i][1] = color(new RGB(Math.min(255, rgb.red + 30),
                        Math.min(255, rgb.green + 30), Math.min(255, rgb.blue + 30)));
            }
        }
    }

    private RGB rgb(int value) { return new RGB((value >> 16) & 255, (value >> 8) & 255, value & 255); }
    private Color color(RGB rgb) { return resources.create(ColorDescriptor.createFrom(rgb)); }
    @Override public Font getNameFont() { return nameFont; }
    @Override public Font getNameFontHighlite() { return nameFont; }
    @Override public int getTrackHeight() { return trackHeight; }
    @Override public Color getColor(WaveformColors role) { return colors[role.ordinal()]; }
    @Override public Color[] computeColor(String name) {
        Color[] generator;
        if (theme == ViewerTheme.CLASSIC && name == null) generator = new Color[] {color(rgb(0xc80000)), color(rgb(0xff0000))};
        else {
            int hash = name == null ? 0 : name.hashCode();
            int index = theme == ViewerTheme.CLASSIC ? Math.abs(hash % transactionColors.length)
                    : Math.floorMod(hash, transactionColors.length);
            generator = transactionColors[index];
        }
        return new Color[] {transactionFill == null ? generator[0] : transactionFill,
                transactionHighlight == null ? generator[1] : transactionHighlight};
    }
    @Override public Color getControlBackground() {
        return controlBackground;
    }
    @Override public Color getControlForeground() {
        return controlForeground;
    }
    @Override public Color getHeaderBackground() {
        return headerBackground;
    }
    @Override public Color getSelectionBackground() {
        return theme == ViewerTheme.CLASSIC ? display.getSystemColor(SWT.COLOR_LIST_SELECTION)
                : IWaveformStyleProvider.super.getSelectionBackground();
    }
    @Override public Color getSelectionForeground() {
        return theme == ViewerTheme.CLASSIC ? display.getSystemColor(SWT.COLOR_LIST_SELECTION_TEXT)
                : IWaveformStyleProvider.super.getSelectionForeground();
    }
    @Override public Color getSashColor() {
        return theme == ViewerTheme.CLASSIC ? display.getSystemColor(SWT.COLOR_GRAY) : IWaveformStyleProvider.super.getSashColor();
    }
    @Override public Color getControlSeparator() {
        return theme == ViewerTheme.CLASSIC ? display.getSystemColor(SWT.COLOR_DARK_GRAY)
                : IWaveformStyleProvider.super.getControlSeparator();
    }
    public Color getAccentColor() {
        return theme == ViewerTheme.CLASSIC ? display.getSystemColor(SWT.COLOR_LINK_FOREGROUND) : getColor(WaveformColors.LINE_HIGHLITE);
    }
    @Override public void close() { resources.dispose(); }
}
