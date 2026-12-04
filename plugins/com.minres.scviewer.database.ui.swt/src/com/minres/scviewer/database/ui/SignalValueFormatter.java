/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui;

import java.math.BigInteger;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.IEvent;

/** Shared formatting for the value column and pointer-value hover. */
public final class SignalValueFormatter {
    private static final String[] TIME_UNITS = {"s", "ms", "us", "ns", "ps", "fs"};
    private SignalValueFormatter() { }

    public static String format(IEvent[] values, TrackEntry.ValueDisplay display) {
        if (values == null || values.length == 0) return "---";
        if (values[0] instanceof BitVector vector) {
            if (vector.getWidth() == 1) return "b'" + vector;
            return switch (display) {
            case SIGNED -> vector.toSignedValue().toString();
            case UNSIGNED -> vector.toUnsignedValue().toString();
            case BINARY -> vector.toString();
            default -> "h'" + vector.toHexString();
            };
        }
        if (values[0] instanceof DoubleVal real)
            return display == TrackEntry.ValueDisplay.TIME ? formatTime(real.value)
                    : real.value > 0.001 ? String.format("%1$,.3f", real.value) : Double.toString(real.value);
        return "---";
    }

    /** Real signal time values are recorded in seconds, independently of the recording's timestamp scale. */
    private static String formatTime(double seconds) {
        if (!Double.isFinite(seconds)) return Double.toString(seconds);
        if (seconds == 0) return "0s";
        BigDecimal value = BigDecimal.valueOf(seconds);
        int unit = 0;
        while (value.abs().compareTo(BigDecimal.ONE) < 0 && unit < TIME_UNITS.length - 1) {
            value = value.movePointRight(3);
            unit++;
        }
        return value.stripTrailingZeros().toPlainString() + TIME_UNITS[unit];
    }

    public record HoverValue(String format, String value) { }

    public static String formatHover(IEvent[] values) {
        return hoverValues(values).stream().map(row -> row.format() + ": " + row.value()).collect(Collectors.joining("\n"));
    }

    public static List<HoverValue> hoverValues(IEvent[] values) {
        return hoverValues(values, TrackEntry.ValueDisplay.DEFAULT);
    }

    public static List<HoverValue> hoverValues(IEvent[] values, TrackEntry.ValueDisplay display) {
        if (values == null || values.length == 0 || !(values[0] instanceof BitVector vector))
            return List.of(new HoverValue("Value", format(values, display)));
        String bits = vector.toString();
        boolean known = bits.chars().allMatch(bit -> bit == '0' || bit == '1');
        String signed = "N/A (X/Z)", unsigned = signed;
        if (known) {
            BigInteger number = new BigInteger(bits, 2);
            unsigned = number.toString();
            signed = (bits.charAt(0) == '1' ? number.subtract(BigInteger.ONE.shiftLeft(vector.getWidth())) : number).toString();
        }
        return List.of(new HoverValue("signed", signed), new HoverValue("unsigned", unsigned),
                new HoverValue("hex", "0x" + vector.toHexString().toUpperCase(Locale.ROOT)),
                new HoverValue("oct", "0o" + groupedDigits(bits, 3)));
    }

    private static String groupedDigits(String bits, int groupSize) {
        StringBuilder result = new StringBuilder();
        for (int start = 0; start < bits.length();) {
            int end = start == 0 ? (bits.length() - 1) % groupSize + 1 : start + groupSize;
            int number = 0;
            boolean unknown = false, highImpedance = false;
            for (int i = start; i < end; i++) {
                char bit = bits.charAt(i);
                number = number * 2 + (bit == '1' ? 1 : 0);
                unknown |= bit == 'x' || bit == 'X';
                highImpedance |= bit == 'z' || bit == 'Z';
            }
            char digit = unknown ? 'X' : highImpedance ? 'Z' : Character.toUpperCase(Character.forDigit(number, 1 << groupSize));
            if (digit != '0' || result.length() > 0 || end == bits.length()) result.append(digit);
            start = end;
        }
        return result.toString();
    }

}
