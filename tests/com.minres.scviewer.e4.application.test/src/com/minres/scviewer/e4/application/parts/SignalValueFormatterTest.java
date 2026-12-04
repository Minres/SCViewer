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
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.ui.SignalValueFormatter;
import com.minres.scviewer.database.ui.TrackEntry.ValueDisplay;

public class SignalValueFormatterTest {
    @Test public void realTimeValuesAreSecondsAndUseAnAppropriateUnit() {
        for (var entry : Map.ofEntries(Map.entry(0.0, "0s"), Map.entry(-0.0, "0s"),
                Map.entry(1.5, "1.5s"), Map.entry(0.0015, "1.5ms"), Map.entry(1.5e-6, "1.5us"),
                Map.entry(1.5e-9, "1.5ns"), Map.entry(1.5e-12, "1.5ps"), Map.entry(1.5e-15, "1.5fs"),
                Map.entry(2.5e-16, "0.25fs"), Map.entry(-1.5e-6, "-1.5us"), Map.entry(Double.NaN, "NaN"),
                Map.entry(Double.POSITIVE_INFINITY, "Infinity"), Map.entry(Double.NEGATIVE_INFINITY, "-Infinity")).entrySet()) {
            IEvent[] events = {new DoubleVal(entry.getKey())};
            assertEquals(entry.getValue(), SignalValueFormatter.format(events, ValueDisplay.TIME));
            assertEquals(entry.getValue(), SignalValueFormatter.hoverValues(events, ValueDisplay.TIME).get(0).value());
        }
        assertEquals("---", SignalValueFormatter.format(null, ValueDisplay.TIME));
        assertEquals("---", SignalValueFormatter.format(new IEvent[0], ValueDisplay.TIME));
    }

    @Test public void timeFormattingIsLocaleIndependentAndDoesNotRoundSmallValuesToZero() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            assertEquals("1.5ns", SignalValueFormatter.format(new IEvent[]{new DoubleVal(1.5e-9)}, ValueDisplay.TIME));
            for (double value : new double[]{Double.MIN_VALUE, Double.MAX_VALUE}) {
                String formatted = SignalValueFormatter.format(new IEvent[]{new DoubleVal(value)}, ValueDisplay.TIME);
                int exponent = formatted.endsWith("fs") ? -15 : 0;
                String number = formatted.substring(0, formatted.length() - (exponent == -15 ? 2 : 1));
                assertEquals(0, java.math.BigDecimal.valueOf(value).compareTo(new java.math.BigDecimal(number).scaleByPowerOfTen(exponent)));
            }
        } finally { Locale.setDefault(previous); }
    }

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
