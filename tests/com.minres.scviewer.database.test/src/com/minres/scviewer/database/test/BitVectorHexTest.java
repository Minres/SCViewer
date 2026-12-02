/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.test;

import static org.junit.Assert.*;

import java.math.BigInteger;
import java.util.Locale;
import java.util.Random;

import org.junit.Test;

import com.minres.scviewer.database.BitVector;

public class BitVectorHexTest {
    private void assertHex(int width, BigInteger value) {
        String binary = value.toString(2);
        binary = "0".repeat(width - binary.length()) + binary;
        assertEquals("Width " + width + ", bits " + binary, value.toString(16).toUpperCase(Locale.ROOT),
                BitVector.fromString(width, binary).toHexString());
    }

    @Test public void allFiveBitAddressesHaveTheCorrectHexadecimalValue() {
        for (int value = 0; value < 32; value++) assertHex(5, BigInteger.valueOf(value));
    }

    @Test public void knownValuesMatchBigIntegerAcrossPartialNibblesAndPackedWordBoundaries() {
        Random random = new Random(0x5C71E);
        for (int width = 1; width <= 129; width++) {
            assertHex(width, BigInteger.ZERO);
            assertHex(width, BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE));
            for (int bit = 0; bit < width; bit++) assertHex(width, BigInteger.ONE.shiftLeft(bit));
            for (int sample = 0; sample < 20; sample++) assertHex(width, new BigInteger(width, random));
        }
    }

    @Test public void unknownAndHighImpedanceBitsStayInTheirOwnNibble() {
        assertEquals("x5", BitVector.fromString(5, "x0101").toHexString());
        assertEquals("z5", BitVector.fromString(5, "z0101").toHexString());
        assertEquals("1x", BitVector.fromString(5, "1000x").toHexString());
        assertEquals("1z", BitVector.fromString(5, "1000z").toHexString());
        assertEquals("x", BitVector.fromString(8, "0000xz01").toHexString());
        assertEquals("x", BitVector.fromString(8, "0000zx01").toHexString());
        assertEquals("z", BitVector.fromString(8, "0000zzzz").toHexString());
        assertEquals("xx", BitVector.fromString(5, "xxxxx").toHexString());
        assertEquals("zz", BitVector.fromString(5, "zzzzz").toHexString());
        assertEquals("x0z", BitVector.fromString(9, "x0000000z").toHexString());
    }

    @Test public void zeroAndLeadingZerosKeepTheirExistingRepresentation() {
        assertEquals("0", new BitVector(0).toHexString());
        assertEquals("0", BitVector.fromString(5, "00000").toHexString());
        assertEquals("A", BitVector.fromString(9, "000001010").toHexString());
        assertEquals("100", BitVector.fromString(9, "100000000").toHexString());
    }
}
