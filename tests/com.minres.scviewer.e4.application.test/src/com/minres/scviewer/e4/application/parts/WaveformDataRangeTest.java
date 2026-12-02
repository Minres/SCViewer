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
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.junit.Test;
import com.minres.scviewer.database.*;
import com.minres.scviewer.database.ui.swt.DatabaseUiPlugin;

public class WaveformDataRangeTest {
    private final Class<?> type;
    private final Method range;
    private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
    private final AtomicInteger changes = new AtomicInteger();
    private final AtomicInteger reads = new AtomicInteger();
    private final Thread owner = Thread.currentThread();
    public WaveformDataRangeTest() throws Exception {
        type = DatabaseUiPlugin.class.getClassLoader().loadClass("com.minres.scviewer.database.ui.swt.internal.WaveformData");
        range = type.getDeclaredMethod("range", IWaveform.class, long.class, long.class, boolean.class);
        range.setAccessible(true);
    }
    private Object data() throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor(Consumer.class, Runnable.class);
        constructor.setAccessible(true);
        return constructor.newInstance((Consumer<Runnable>)callbacks::add, (Runnable)changes::incrementAndGet);
    }
    private void close(Object data) throws Exception {
        Method close = type.getDeclaredMethod("close"); close.setAccessible(true); close.invoke(data);
    }
    private IWaveform waveform() {
        EventList events = new EventList();
        events.put(0, new DoubleVal(0)); events.put(10, new DoubleVal(100));
        return new EmptyWaveform("analog") {
            @Override public IEventList getEvents() {
                assertNotSame("Recording access must stay off the owner thread", owner, Thread.currentThread());
                reads.incrementAndGet();
                return events;
            }
        };
    }
    private Runnable completion() throws Exception {
        Runnable task = callbacks.poll(5, TimeUnit.SECONDS);
        assertNotNull("Range preparation did not complete", task);
        return task;
    }
    @Test public void preparesVisibleExtremaOffOwnerThreadAndReusesCachedRange() throws Exception {
        Object data = data(); IWaveform waveform = waveform();
        try {
            assertNull(range.invoke(data, waveform, 5L, 10L, false));
            completion().run();
            Object ready = range.invoke(data, waveform, 5L, 10L, false);
            assertNotNull(ready);
            assertSame(ready, range.invoke(data, waveform, 5L, 10L, false));
            assertEquals(1, reads.get());
            assertEquals(1, changes.get());
            Method offset = ready.getClass().getMethod("offset", double.class, int.class);
            // Include the value active before the viewport's left edge.
            assertTrue((int)offset.invoke(ready, 0.0, 100) < 10);
            assertTrue((int)offset.invoke(ready, 100.0, 100) > 90);
        } finally { close(data); }
    }
    @Test public void supersededAndClosedRangesCannotPublishQueuedResults() throws Exception {
        Object data = data(); IWaveform waveform = waveform();
        try {
            range.invoke(data, waveform, 0L, 10L, false);
            Runnable stale = completion();
            range.invoke(data, waveform, 1L, 10L, false);
            Runnable latest = completion();
            stale.run();
            assertEquals(0, changes.get());
            latest.run();
            assertEquals(1, changes.get());
            range.invoke(data, waveform, 2L, 10L, false);
            Runnable closing = completion();
            close(data); closing.run();
            assertEquals(1, changes.get());
            assertNull(range.invoke(data, waveform, 2L, 10L, false));
        } finally { close(data); }
    }
}
