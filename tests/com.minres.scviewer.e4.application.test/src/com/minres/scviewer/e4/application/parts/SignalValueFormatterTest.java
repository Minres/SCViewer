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

import java.math.BigInteger;
import java.util.Locale;
import java.util.Map;

import org.junit.Test;

import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.IEvent;
import com.minres.scviewer.database.ui.SignalValueFormatter;
import com.minres.scviewer.database.ui.TrackEntry.ValueDisplay;

public class SignalValueFormatterTest {
    private String hoverHex(IEvent[] events) {
        return SignalValueFormatter.hoverValues(events).stream().filter(row -> row.format().equals("hex"))
                .findFirst().orElseThrow().value();
    }

    @Test public void waveformValueColumnAndHoverAgreeWithIndependentNumericHexValues() {
        for (int width : new int[]{5, 6, 7, 9, 17, 33, 65, 129}) {
            BigInteger mask = BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE);
            for (BigInteger value : new BigInteger[]{BigInteger.ZERO, BigInteger.valueOf(5),
                    BigInteger.valueOf(10), mask, BigInteger.ONE.shiftLeft(width - 1)}) {
                String bits = value.toString(2);
                String binary = "0".repeat(width - bits.length()) + bits;
                BitVector vector = BitVector.fromString(width, binary);
                IEvent[] events = {vector};
                String expected = value.toString(16).toUpperCase(Locale.ROOT);
                assertEquals(expected, vector.toHexString()); // The waveform label's conversion.
                assertEquals("h'" + expected, SignalValueFormatter.format(events, ValueDisplay.DEFAULT));
                assertEquals("0x" + expected, hoverHex(events));
                assertEquals(binary, SignalValueFormatter.format(events, ValueDisplay.BINARY));
                assertEquals(value.toString(), SignalValueFormatter.format(events, ValueDisplay.UNSIGNED));
            }
        }
    }

    @Test public void unknownDigitsAgreeAcrossDisplaysAndKeepTheirCaseConventions() {
        for (var entry : Map.of("x0101", "x5", "z0101", "z5", "0xz01", "x", "0zx01", "x",
                "1000z", "1z").entrySet()) {
            IEvent[] events = {BitVector.fromString(entry.getKey().length(), entry.getKey())};
            assertEquals("h'" + entry.getValue(), SignalValueFormatter.format(events, ValueDisplay.DEFAULT));
            assertEquals("0x" + entry.getValue().toUpperCase(Locale.ROOT), hoverHex(events));
            var rows = SignalValueFormatter.hoverValues(events);
            assertEquals("N/A (X/Z)", rows.get(0).value());
            assertEquals("N/A (X/Z)", rows.get(1).value());
        }
    }
}
