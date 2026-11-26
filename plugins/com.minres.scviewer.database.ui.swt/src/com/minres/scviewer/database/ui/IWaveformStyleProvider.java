/*******************************************************************************
 * Copyright (c) 2020-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui;

import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;

public interface IWaveformStyleProvider {
	
	Font getNameFont();

	Font getNameFontHighlite();
	
	int getTrackHeight();

	Color getColor(WaveformColors type);

	Color[] computeColor(String name);
    default Color getControlBackground() { return getColor(WaveformColors.TRACK_BG_EVEN); }
    default Color getControlForeground() { return getColor(WaveformColors.SIGNAL_TEXT); }
    default Color getHeaderBackground() { return getColor(WaveformColors.TRACK_BG_ODD); }
    default Color getSelectionBackground() { return getColor(WaveformColors.TRACK_BG_HIGHLITE); }
    default Color getSelectionForeground() { return getControlForeground(); }
    default Color getSashColor() { return getColor(WaveformColors.SEPARATOR); }
    default Color getControlSeparator() { return getColor(WaveformColors.SEPARATOR); }

}
