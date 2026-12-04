/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui.swt.internal;



import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;

import com.minres.scviewer.database.BitVector;
import com.minres.scviewer.database.BitValue;
import com.minres.scviewer.database.DoubleVal;
import com.minres.scviewer.database.EventEntry;
import com.minres.scviewer.database.IEvent;
import com.minres.scviewer.database.IEventList;
import com.minres.scviewer.database.IWaveform;
import com.minres.scviewer.database.ui.TrackEntry;
import com.minres.scviewer.database.ui.SignalValueFormatter;
import com.minres.scviewer.database.ui.WaveformColors;

public class SignalPainter extends TrackPainter {
	private class SignalChange {
		long time;
		IEvent value;
		boolean fromMap;

		public SignalChange(EventEntry entry) {
			time = entry.timestamp;
			value = entry.events[0];
			fromMap = true;
		}

		public void set(EventEntry entry, Long actTime) {
			if (entry != null) {
				time = entry.timestamp;
				value = entry.events[0];
				fromMap = true;
			} else {
				time = actTime;
				fromMap = false;
			}
		}

		public void assign(SignalChange other) {
			time = other.time;
			value = other.value;
			fromMap = other.fromMap;
		}
	}

	private final WaveformCanvas waveCanvas;

	int yOffsetT;
	int yOffsetM;
	int yOffsetB;
	/// maximum visible canvas position in canvas coordinates
	int maxPosX;
	/// maximum visible position in waveform coordinates
	int maxValX;

	public SignalPainter(WaveformCanvas txDisplay, boolean even, TrackEntry trackEntry) {
		super(trackEntry, even);
		this.waveCanvas = txDisplay;
	}

	private int getXPosEnd(long time) {
		long ltmp = time / this.waveCanvas.getScale();
		return ltmp > maxPosX ? maxPosX : (int) ltmp;
	}

	public void paintArea(Projection proj, Rectangle area) {
		IWaveform signal = trackEntry.waveform;
		if (trackEntry.selected)
			proj.setBackground(this.waveCanvas.styleProvider.getColor(WaveformColors.TRACK_BG_HIGHLITE));
		else
			proj.setBackground(this.waveCanvas.styleProvider.getColor(even ? WaveformColors.TRACK_BG_EVEN : WaveformColors.TRACK_BG_ODD));
		proj.setFillRule(SWT.FILL_EVEN_ODD);
		proj.fillRectangle(area);

		long scaleFactor = this.waveCanvas.getScale();
		long beginPos = area.x;
		long beginTime = beginPos*scaleFactor;
		long endTime = beginTime + area.width*scaleFactor;

		EventEntry first = waveCanvas.events(signal).floorEntry(beginTime);
		if (first == null)
			first = waveCanvas.events(signal).firstEntry();
		if (first == null || Long.compareUnsigned(first.timestamp, endTime) > 0) return;
		beginTime = first.timestamp;
		proj.setForeground(this.waveCanvas.styleProvider.getColor(WaveformColors.LINE));
		proj.setLineStyle(SWT.LINE_SOLID);
		proj.setLineWidth(1);
		IEventList entries = waveCanvas.events(signal).subMap(beginTime, true, endTime);
		if (entries.isEmpty()) return;
		SignalChange left = new SignalChange(entries.firstEntry());
		SignalChange right = new SignalChange(entries.higherEntry(left.time) != null ? entries.higherEntry(left.time) : entries.firstEntry());
		maxPosX = area.x + area.width;
		yOffsetT = this.waveCanvas.styleProvider.getTrackHeight() / 5 + area.y;
		yOffsetM = this.waveCanvas.styleProvider.getTrackHeight() / 2 + area.y;
		yOffsetB = 4 * this.waveCanvas.styleProvider.getTrackHeight() / 5 + area.y;
		int xSigChangeBeginVal = Math.max(area.x, (int) (left.time / this.waveCanvas.getScale()));
		int xSigChangeBeginPos = area.x;
		int xSigChangeEndPos = Math.max(area.x, getXPosEnd(right.time));

		boolean multiple = false;
		if (xSigChangeEndPos == xSigChangeBeginPos) {
			// this can trigger if
			// a) left == right
			// b) left to close to right
			if (left.time == right.time) {
				right.time = endTime;
			} else {
				multiple = true;
				long eTime = (xSigChangeBeginVal + 1) * this.waveCanvas.getScale();
				right.set(entries.floorEntry(eTime), endTime);
				right.time = eTime;
			}
			xSigChangeEndPos = getXPosEnd(right.time);
		}


		SignalStencil stencil = getStencil(proj.getGC(), left, entries);
		if(stencil!=null) { 
			do {
				stencil.draw(proj, area, left.value, right.value, xSigChangeBeginPos, xSigChangeEndPos, multiple);
				if (right.time >= endTime)
					break;
				left.assign(right);
				xSigChangeBeginPos = xSigChangeEndPos;
				right.set(entries.higherEntry(left.time), endTime);
				xSigChangeEndPos = getXPosEnd(right.time);
				multiple = false;
				if (xSigChangeEndPos == xSigChangeBeginPos) {
					multiple = true;
					long eTime = (xSigChangeBeginPos + 1) * this.waveCanvas.getScale();
					EventEntry entry = entries.floorEntry(eTime);
					if(entry!=null && entry.timestamp> right.time)
						right.set(entry, endTime);
					xSigChangeEndPos = getXPosEnd(eTime);
				}
			} while (left.time < endTime);
			stencil.dispose();
		}
	}

	private SignalStencil getStencil(GC gc, SignalChange left, IEventList entries) {
		IEvent val = left.value;
		if(val instanceof BitVector) {
			BitVector bv = (BitVector) val;
			if(bv.getWidth()==1)
				return new SingleBitStencil();				
			if(trackEntry.waveDisplay==TrackEntry.WaveDisplay.DEFAULT)
				return new ValueStencil(gc);
			else
				return analogStencil(false,
						trackEntry.waveDisplay==TrackEntry.WaveDisplay.CONTINOUS,
						trackEntry.valueDisplay==TrackEntry.ValueDisplay.SIGNED);
		} else if (val instanceof DoubleVal)
			return trackEntry.waveDisplay == TrackEntry.WaveDisplay.VALUES ? new ValueStencil(gc)
					: analogStencil(true, trackEntry.waveDisplay==TrackEntry.WaveDisplay.CONTINOUS, false);
		else
			return null;
	}

    private SignalStencil analogStencil(boolean real, boolean continuous, boolean signed) {
        AnalogRange range = waveCanvas.range(trackEntry.waveform, signed);
        return range == null ? null : real ? new RealStencil(range, continuous) : new MultiBitStencilAnalog(range, continuous, signed);
    }

	private interface SignalStencil {

		public void draw(Projection proj, Rectangle area, IEvent left, IEvent right, int xBegin, int xEnd, boolean multiple);

		public void dispose();
	}

	private class ValueStencil implements SignalStencil {

		private final Font font;

		public ValueStencil(GC gc) {
			font = waveCanvas.signalFont(gc);
		}
		public void dispose() { }

		public void draw(Projection proj, Rectangle area, IEvent left, IEvent right, int xBegin, int xEnd, boolean multiple) {
			Color colorBorder = waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_CHANGE);
			IEvent last = left;
            if (last instanceof DoubleVal real)
                colorBorder = waveCanvas.styleProvider.getColor(Double.isFinite(real.value) ? WaveformColors.SIGNAL_REAL : WaveformColors.SIGNAL_NAN);
            if (last instanceof BitVector vector) {
                boolean unknown = false, highImpedance = false;
                for (int bit = 0; bit < vector.getWidth(); bit++) {
                    BitValue value = vector.getValue(bit);
                    if (value == BitValue.X) { unknown = true; break; }
                    highImpedance |= value == BitValue.Z;
                }
                if (unknown) colorBorder = waveCanvas.styleProvider.getColor(WaveformColors.SIGNALX);
                else if (highImpedance) colorBorder = waveCanvas.styleProvider.getColor(WaveformColors.SIGNALZ);
            }
			int width = xEnd - xBegin;
			switch(width) {
			default: {
				int[] points = { 
						xBegin,     yOffsetM, 
						xBegin + 1, yOffsetT, 
						xEnd - 1,   yOffsetT, 
						xEnd,       yOffsetM, 
						xEnd - 1,   yOffsetB, 
						xBegin + 1, yOffsetB
				};
				proj.setForeground(colorBorder);
				proj.drawPolygon(points);
				proj.setForeground(waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_TEXT));
				String label = SignalValueFormatter.format(new IEvent[]{last}, trackEntry.valueDisplay);
                if (last instanceof BitVector && label.startsWith("h'")) label = label.substring(2);

				if (xBegin < area.x) {
					xBegin = area.x;
					width = xEnd - xBegin;
				}
                GC gc = proj.getGC();
                Font previous = gc.getFont();
                Rectangle clipping = proj.getClipping();
                try {
                    gc.setFont(font);
                    Point bb = gc.textExtent(label);
                    String ext = "";
                    while (width - 6 < bb.x && label.length() > 1) {
                        label = label.substring(0, label.length() - 1);
                        ext = "+";
                        bb = gc.textExtent(label + ext);
                    }
                    if (width > bb.x + 6) {
                        proj.setClipping(xBegin + 3, yOffsetT, xEnd - xBegin - 5, yOffsetB - yOffsetT);
                        proj.drawText(label + ext, xBegin + 3, yOffsetM - bb.y / 2);
                    }
                } finally {
                    proj.setClipping(clipping);
                    gc.setFont(previous);
                }
				break;
			}
			case 2:
			case 1:
				proj.setForeground(colorBorder);
				proj.drawPolygon(new int[]{/*tl*/xBegin, yOffsetT,/*tr*/xEnd, yOffsetT,/*br*/xEnd, yOffsetB,/*bl*/xBegin, yOffsetB});
				break;
			case 0:
				proj.setForeground(colorBorder);
				proj.drawLine(xBegin, yOffsetT, xBegin, yOffsetB);
				break;
			}
		}

	}

	private class MultiBitStencilAnalog implements SignalStencil {

		final boolean continous;
		final boolean signed;
        private final AnalogRange range;
        public MultiBitStencilAnalog(AnalogRange range, boolean continous, boolean signed) {
            this.range = range; this.continous = continous; this.signed = signed;
        }

		public void dispose() {	}

		public void draw(Projection proj, Rectangle area, IEvent left, IEvent right, int xBegin, int xEnd, boolean multiple) {
            BitVector leftBits = (BitVector) left, rightBits = (BitVector) right;
            proj.setForeground(waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_REAL));
            int yOffsetLeft = range.offset(signed ? leftBits.toSignedValue() : leftBits.toUnsignedValue(), yOffsetB-yOffsetT);
            int yOffsetRight = range.offset(signed ? rightBits.toSignedValue() : rightBits.toUnsignedValue(), yOffsetB-yOffsetT);
			if(continous) {
				if (xEnd > maxPosX) {
					proj.drawLine(xBegin, yOffsetB-yOffsetLeft, maxPosX, yOffsetB-yOffsetRight);
				} else {
					proj.drawLine(xBegin, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetRight);
				}
			} else {
				if (xEnd > maxPosX) {
					proj.drawLine(xBegin, yOffsetB-yOffsetLeft, maxPosX, yOffsetB-yOffsetLeft);
				} else {
					proj.drawLine(xBegin, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetLeft);
					if(yOffsetRight!=yOffsetLeft) {
						proj.drawLine(xEnd, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetRight);
					}
				}
			}
		}
	}

	private class SingleBitStencil implements SignalStencil {
		public void dispose() {	}

		public void draw(Projection proj, Rectangle area, IEvent left, IEvent right, int xBegin, int xEnd, boolean multiple) {
			if (multiple) {
				proj.setForeground(waveCanvas.styleProvider.getColor(WaveformColors.SIGNALU));
				proj.drawLine(xBegin, yOffsetT, xBegin, yOffsetB);
				if(xEnd>xBegin) 
					proj.drawLine(xEnd, yOffsetT, xEnd, yOffsetB);
			} else {
				Color color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNALX);
				int yOffset = yOffsetM;
				switch (((BitVector) left).getValue()[0]) {
				case '1':
					color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL1);
					yOffset = yOffsetT;
					break;
				case '0':
					color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL0);
					yOffset = yOffsetB;
					break;
				case 'Z':
					color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNALZ);
					break;
				default:
				}
				proj.setForeground(color);
				if (xEnd > maxPosX) {
					proj.drawLine(xBegin, yOffset, maxPosX, yOffset);
				} else {
					proj.drawLine(xBegin, yOffset, xEnd, yOffset);
					int yNext = yOffsetM;
					switch (((BitVector) right).getValue()[0]) {
					case '1':
						yNext = yOffsetT;
						break;
					case '0':
						yNext = yOffsetB;
						break;
					default:
					}
					if (yOffset != yNext) {
						Color transition_color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_CHANGE);
						proj.setForeground(transition_color);
						proj.drawLine(xEnd, yOffset, xEnd, yNext);
					}
				}
			}
		}
	}

	private class RealStencil implements SignalStencil {

        private final AnalogRange range;
        private final boolean continous;
        public RealStencil(AnalogRange range, boolean continous) {
            this.range = range; this.continous = continous;
        }

		public void dispose() {	}

		public void draw(Projection proj, Rectangle area, IEvent left, IEvent right, int xBegin, int xEnd, boolean multiple) {
			double leftVal = ((DoubleVal) left).value;
			double rightVal= ((DoubleVal) right).value;
			if(!Double.isFinite(leftVal)) {
				Color color = waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_NAN);
				int width = xEnd - xBegin;
				if (width > 1) {
					int[] points = { 
							xBegin, yOffsetT, 
							xEnd,   yOffsetT, 
							xEnd,   yOffsetB, 
							xBegin, yOffsetB
					};
					proj.setForeground(color);
					proj.drawPolygon(points);
					proj.setBackground(color);
					proj.fillPolygon(points);
				} else {
					proj.setForeground(color);
					proj.drawLine(xEnd, yOffsetT, xEnd, yOffsetB);
				}
			} else {				
				proj.setForeground(waveCanvas.styleProvider.getColor(WaveformColors.SIGNAL_REAL));
				int yOffsetLeft = range.offset(leftVal, yOffsetB-yOffsetT);
				int yOffsetRight = !Double.isFinite(rightVal)?yOffsetLeft:range.offset(rightVal, yOffsetB-yOffsetT);
				if(continous) {
					if (xEnd > maxPosX) {
						proj.drawLine(xBegin, yOffsetB-yOffsetLeft, maxPosX, yOffsetB-yOffsetRight);
					} else {
						proj.drawLine(xBegin, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetRight);
					}
				} else {
					if (xEnd > maxPosX) {
						proj.drawLine(xBegin, yOffsetB-yOffsetLeft, maxPosX, yOffsetB-yOffsetLeft);
					} else {
						proj.drawLine(xBegin, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetLeft);
						if(yOffsetRight!=yOffsetLeft) {
							proj.drawLine(xEnd, yOffsetB-yOffsetLeft, xEnd, yOffsetB-yOffsetRight);
						}
					}
				}
			}
		}
	}

}
