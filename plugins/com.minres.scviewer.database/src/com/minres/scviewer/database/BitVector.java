/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database;

import java.math.BigInteger;

/**
 * The Class BitVector.
 */
public class BitVector implements IEvent {

	/** The width. */
	private final int width;

	/** The packed values. */
	private int[] packedValues;

	/**
	 * Instantiates a new bit vector.
	 *
	 * @param netWidth the net width
	 */
	public BitVector(int netWidth) {
		this.width = netWidth;
		packedValues = new int[(netWidth + 15) / 16];
		for (int i = 0; i < packedValues.length; i++)
			packedValues[i] = 0;
	}

	public static BitVector fromString(int netWidth, String value){
		BitVector bv = new BitVector(netWidth);
		int stringIndex = 0;
		for (int convertedIndex = netWidth -1; convertedIndex >=0; convertedIndex--) {
			if(convertedIndex<value.length()) {
				switch (value.charAt(stringIndex++)) {
				case 'z':
					bv.setValue(convertedIndex, BitValue.Z);
					break;

				case '1':
					bv.setValue(convertedIndex, BitValue.ONE);
					break;

				case '0':
					bv.setValue(convertedIndex, BitValue.ZERO);
					break;

				case 'x':
					bv.setValue(convertedIndex, BitValue.X);
					break;

				default:
					bv.setValue(convertedIndex, BitValue.X);
				}
			} else {
				bv.setValue(convertedIndex, BitValue.ZERO);
			}
		}
		return bv;
	}
	/**
	 * Sets the value.
	 *
	 * @param i     the i
	 * @param value the value
	 */
	public void setValue(int i, BitValue value) {
		int bitIndex = i * 2;
		int wordOffset = bitIndex >> 5;
		int bitOffset = bitIndex & 31;
		packedValues[wordOffset] &= ~(3 << bitOffset);
		packedValues[wordOffset] |= value.ordinal() << bitOffset;
	}

	/**
	 * Gets the value.
	 *
	 * @return the value
	 */
	public char[] getValue() {
		int bitOffset = 0;
		int wordOffset = 0;
		char[] res = new char[width];
		// Copy values out of packed array
		for (int i = 0; i < width; i++) {
			int currentWord = (packedValues[wordOffset] >> bitOffset) & 3;
			res[width - i - 1] = BitValue.fromOrdinal(currentWord).toChar();
			bitOffset += 2;
			if (bitOffset == 32) {
				wordOffset++;
				bitOffset = 0;
			}
		}
		return res;
	}

	/** Read a bit by its zero-based position, with bit 0 the least significant bit. */
	public BitValue getValue(int index) {
		if (index < 0 || index >= width) throw new IndexOutOfBoundsException(index);
		return BitValue.fromOrdinal((packedValues[index / 16] >>> ((index % 16) * 2)) & 3);
	}

	/**
	 * Sets the value.
	 *
	 * @param value the new value
	 */
	public void setValue(char[] value) {
		int bitIndex = width;
		int wordOffset = bitIndex >> 4;
		int bitOffset = (bitIndex * 2) % 32;
		for (int i = Math.min(value.length, width) - 1; i >= 0; i--) {
			packedValues[wordOffset] |= BitValue.fromChar(value[i]).ordinal() << bitOffset;
			bitOffset += 2;
			if (bitOffset == 32) {
				wordOffset++;
				bitOffset = 0;
			}
		}
	}

	/**
	 * Gets the width.
	 *
	 * @return the width
	 */
	public int getWidth() {
		return width;
	}

	/**
	 * To string.
	 *
	 * @return the string
	 */
	public String toString() {
		return new String(getValue());
	}

	/**
	 * To hex string.
	 *
	 * @return the string
	 */
	public String toHexString() {
		int digits = (width - 1) / 4 + 1;
		StringBuilder result = new StringBuilder(digits);
		// Align nibbles to bit zero; only the most significant nibble may be partial.
		for (int start = (digits - 1) * 4; start >= 0; start -= 4) {
			int number = 0;
			boolean unknown = false, highImpedance = false;
			for (int bit = 0; bit < 4 && start + bit < width; bit++) {
				switch (getValue(start + bit)) {
				case ONE: number |= 1 << bit; break;
				case X: unknown = true; break;
				case Z: highImpedance = true; break;
				default: break;
				}
			}
			// An unknown bit takes precedence over high impedance within a nibble.
			char digit = unknown ? 'x' : highImpedance ? 'z' : "0123456789ABCDEF".charAt(number);
			if (digit != '0' || result.length() > 0 || start == 0) result.append(digit);
		}
		return result.toString();
	}

	/**
	 * To unsigned value.
	 *
	 * @return the long
	 */
	public BigInteger toUnsignedValue() {
		BigInteger res = BigInteger.ZERO;
		int bitOffset = 0;
		int wordOffset = 0;
		int currentWord = 0;
		// Copy values out of packed array
		for (int i = 0; i < width; i++) {
			if (bitOffset == 0)
				currentWord = packedValues[wordOffset];
			switch (currentWord & 3) {
			case 1:
				res=res.add(BigInteger.ONE.shiftLeft(i));
				break;
			case 2:
			case 3:
				return BigInteger.ZERO;
			default:
				break;
			}
			bitOffset += 2;
			if (bitOffset == 32) {
				wordOffset++;
				bitOffset = 0;
			} else {
				currentWord >>= 2;
			}
		}
		return res;
	}

	/**
	 * To signed value.
	 *
	 * @return the long
	 */
	public BigInteger toSignedValue() {
		BigInteger res = toUnsignedValue();
		BigInteger pos_max = BigInteger.ONE.shiftLeft(width-1);
		if(res.compareTo(pos_max)<0)
			return res;
		else {
			return res.subtract(BigInteger.ONE.shiftLeft(width));
		}
	}

	/**
	 * Gets the kind.
	 *
	 * @return the kind
	 */
	@Override
	public EventKind getKind() {
		return EventKind.SINGLE;
	}

	/**
	 * Duplicate.
	 *
	 * @return the i event
	 * @throws CloneNotSupportedException the clone not supported exception
	 */
	@Override
	public IEvent duplicate() throws CloneNotSupportedException {
		return (IEvent) this.clone();
	}
}
