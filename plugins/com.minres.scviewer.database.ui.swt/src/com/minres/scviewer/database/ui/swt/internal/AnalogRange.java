/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui.swt.internal;

import java.math.BigInteger;
import com.minres.scviewer.database.*;

/** Immutable extrema prepared on a worker; normalization also handles constant signals. */
public final class AnalogRange {
    private final BigInteger bitMin, bitMax;
    private final double realMin, realMax;
    private AnalogRange(BigInteger bitMin, BigInteger bitMax, double realMin, double realMax) {
        this.bitMin = bitMin; this.bitMax = bitMax;
        this.realMin = realMin; this.realMax = realMax;
    }
    public static AnalogRange from(IEventList events, boolean signed) {
        BigInteger low = null, high = null;
        double realLow = Double.POSITIVE_INFINITY, realHigh = Double.NEGATIVE_INFINITY;
        for (EventEntry entry : events) {
            ReadCancellation.check();
            for (IEvent event : entry.events) {
                if (event instanceof BitVector bits) {
                    BigInteger value = signed ? bits.toSignedValue() : bits.toUnsignedValue();
                    low = low == null ? value : low.min(value);
                    high = high == null ? value : high.max(value);
                } else if (event instanceof DoubleVal real && Double.isFinite(real.value)) {
                    realLow = Math.min(realLow, real.value);
                    realHigh = Math.max(realHigh, real.value);
                }
            }
        }
        return new AnalogRange(low, high, realLow, realHigh);
    }
    public int offset(BigInteger value, int height) {
        if (bitMin == null || bitMin.equals(bitMax)) return height / 2;
        return value.subtract(bitMin).multiply(BigInteger.valueOf(height))
                .divide(bitMax.subtract(bitMin)).max(BigInteger.ZERO).min(BigInteger.valueOf(height)).intValue();
    }
    public int offset(double value, int height) {
        if (!Double.isFinite(value) || !Double.isFinite(realMin) || realMin == realMax) return height / 2;
        // Scaling before subtraction avoids overflow for opposite, very large extrema.
        double scale = Math.max(Math.abs(realMin), Math.abs(realMax));
        double fraction = (value / scale - realMin / scale) / (realMax / scale - realMin / scale);
        return (int) (height * Math.clamp(.5 + (fraction - .5) / 1.05, 0, 1));
    }
}
