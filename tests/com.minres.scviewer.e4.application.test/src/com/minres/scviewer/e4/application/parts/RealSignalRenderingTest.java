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
import static org.junit.Assume.assumeTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.widgets.*;
import org.junit.Test;

import com.minres.scviewer.database.*;
import com.minres.scviewer.database.ui.*;
import com.minres.scviewer.database.ui.swt.WaveformViewFactory;

public class RealSignalRenderingTest {
    private ImageData paint(Canvas canvas) {
        Rectangle bounds = canvas.getClientArea();
        Image image = new Image(canvas.getDisplay(), bounds.width, bounds.height);
        GC gc = new GC(image);
        try {
            Event event = new Event(); event.gc = gc;
            canvas.notifyListeners(SWT.Paint, event);
            return image.getImageData();
        } finally { gc.dispose(); image.dispose(); }
    }

    private int pixels(ImageData image, RGB color, int x1, int y1, int x2, int y2) {
        int count = 0;
        for (int y = y1; y < y2; y++)
            for (int x = x1; x < x2; x++) {
                RGB pixel = image.palette.getRGB(image.getPixel(x, y));
                // Diagonal traces and text are antialiased against the white background.
                boolean matches = color.blue > color.red
                        ? pixel.blue - pixel.red > 64 && pixel.blue - pixel.green > 64
                        : pixel.red < 128 && pixel.green < 128 && pixel.blue < 128;
                if (x != 10 && matches) count++;
            }
        return count;
    }

    @Test public void realSignalsSwitchBetweenStepsContinuousLinesAndTimeValueLabels() throws Exception {
        assumeTrue(!"gtk".equals(SWT.getPlatform()) || System.getenv("DISPLAY") != null);
        Display display = new Display();
        Shell shell = new Shell(display);
        try {
            shell.setSize(1000, 400);
            var styles = new IWaveformStyleProvider() {
                @Override public Font getNameFont() { return display.getSystemFont(); }
                @Override public Font getNameFontHighlite() { return display.getSystemFont(); }
                @Override public int getTrackHeight() { return 80; }
                @Override public Color[] computeColor(String name) { return new Color[]{getColor(WaveformColors.LINE)}; }
                @Override public Color getColor(WaveformColors role) {
                    return display.getSystemColor(switch (role) {
                    case TRACK_BG_EVEN, TRACK_BG_ODD -> SWT.COLOR_WHITE;
                    case SIGNAL_REAL -> SWT.COLOR_BLUE;
                    case SIGNAL_NAN -> SWT.COLOR_RED;
                    default -> SWT.COLOR_BLACK;
                    });
                }
            };
            IWaveformView view = new WaveformViewFactory().createPanel(shell, styles);
            Canvas canvas = (Canvas) view.getWaveformControl();
            EventList events = new EventList();
            events.put(0, new DoubleVal(0)); events.put(100, new DoubleVal(1));
            events.put(200, new DoubleVal(0)); events.put(300, new DoubleVal(Double.NaN));
            var source = new EmptyWaveform("real") {
                @Override public WaveformType getType() { return WaveformType.SIGNAL; }
                @Override public int getWidth() { return 64; }
                @Override public boolean isBitVector() { return false; }
                @Override public IEventList getEvents() { return events; }
            };
            TrackEntry track = view.addWaveform(source, -1);
            track.valueDisplay = TrackEntry.ValueDisplay.TIME;
            view.setMaxTime(10000); view.update(); shell.layout(true, true);
            view.getWaveformZoom().setScale(1); view.getWaveformZoom().setMinVisibleTime(0);
            var ruler = canvas.getClass().getDeclaredField("rulerHeight"); ruler.setAccessible(true);
            int y = ruler.getInt(canvas);
            RGB blue = display.getSystemColor(SWT.COLOR_BLUE).getRGB();
            for (TrackEntry.WaveDisplay mode : new TrackEntry.WaveDisplay[]{TrackEntry.WaveDisplay.DEFAULT,
                    TrackEntry.WaveDisplay.STEP_WISE, TrackEntry.WaveDisplay.CONTINOUS, TrackEntry.WaveDisplay.VALUES}) {
                track.waveDisplay = mode; view.update();
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                ImageData image;
                do {
                    while (display.readAndDispatch()) { }
                    image = paint(canvas);
                    if (pixels(image, blue, 20, y + 15, 80, y + 66) > 0) break;
                    assertTrue("Real signal did not render in " + mode, System.nanoTime() < deadline);
                    Thread.sleep(5);
                } while (true);
                int middle = pixels(image, blue, 48, y + 30, 52, y + 52);
                if (mode == TrackEntry.WaveDisplay.CONTINOUS) assertTrue("Continuous mode must interpolate", middle > 0);
                else assertEquals("Step and value modes must not interpolate", 0, middle);
                if (mode == TrackEntry.WaveDisplay.VALUES)
                    assertTrue("Value mode must paint a time label", pixels(image,
                            display.getSystemColor(SWT.COLOR_BLACK).getRGB(), 3, y + 28, 25, y + 55) > 0);
            }
        } finally { shell.dispose(); while (display.readAndDispatch()) { } display.dispose(); }
    }
}
