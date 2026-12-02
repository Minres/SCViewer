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
import java.lang.reflect.Method;
import java.math.BigInteger;
import org.junit.Test;
import com.minres.scviewer.database.*;
import com.minres.scviewer.database.ui.swt.DatabaseUiPlugin;

public class AnalogRangeTest {
    private final Class<?> type;
    public AnalogRangeTest() throws Exception {
        type = DatabaseUiPlugin.class.getClassLoader().loadClass("com.minres.scviewer.database.ui.swt.internal.AnalogRange");
    }
    private Object range(boolean signed, IEvent... values) throws Exception {
        EventList events = new EventList();
        for (int i = 0; i < values.length; i++) events.put(i, values[i]);
        return type.getMethod("from", IEventList.class, boolean.class).invoke(null, events, signed);
    }
    private int offset(Object range, Object value) throws Exception {
        Method method = type.getMethod("offset", value instanceof BigInteger ? BigInteger.class : double.class, int.class);
        return (int)method.invoke(range, value, 100);
    }
    @Test public void centersConstantRealAndBitSignals() throws Exception {
        assertEquals(50, offset(range(false, new DoubleVal(42), new DoubleVal(42)), 42.0));
        assertEquals(50, offset(range(false, new DoubleVal(0)), 0.0));
        assertEquals(50, offset(range(false, BitVector.fromString(8, "11111111")), BigInteger.valueOf(255)));
        assertEquals(50, offset(range(true, BitVector.fromString(8, "11111111")), BigInteger.valueOf(-1)));
    }
    @Test public void normalizesSignedUnsignedAndWideVectors() throws Exception {
        IEvent[] values = {BitVector.fromString(8, "10000000"), BitVector.fromString(8, "01111111")};
        assertEquals(0, offset(range(true, values), BigInteger.valueOf(-128)));
        assertEquals(100, offset(range(true, values), BigInteger.valueOf(127)));
        assertEquals(0, offset(range(false, values), BigInteger.valueOf(127)));
        assertEquals(100, offset(range(false, values), BigInteger.valueOf(128)));
        Object wide = range(false, new BitVector(256), BitVector.fromString(256, "1".repeat(256)));
        assertEquals(100, offset(wide, BigInteger.ONE.shiftLeft(256).subtract(BigInteger.ONE)));
    }
    @Test public void ignoresNonfiniteSamplesAndAvoidsOverflowAtExtremeValues() throws Exception {
        Object mixed = range(false, new DoubleVal(Double.NaN), new DoubleVal(Double.POSITIVE_INFINITY), new DoubleVal(4));
        assertEquals(50, offset(mixed, 4.0));
        Object extremes = range(false, new DoubleVal(-Double.MAX_VALUE), new DoubleVal(Double.MAX_VALUE));
        assertEquals(50, offset(extremes, 0.0));
        assertTrue(offset(extremes, -Double.MAX_VALUE) < 10);
        assertTrue(offset(extremes, Double.MAX_VALUE) > 90);
        assertEquals(50, offset(range(false, new DoubleVal(Double.NaN)), 0.0));
    }
}
