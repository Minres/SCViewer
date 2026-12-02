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
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import com.minres.scviewer.database.tx.ITx;
import com.minres.scviewer.database.ui.AsyncTransactionData;
import com.minres.scviewer.database.ui.AsyncTransactionData.State;

public class AsyncTransactionDataTest {
    private final BlockingQueue<Runnable> callbacks = new LinkedBlockingQueue<>();
    private ITx transaction(AtomicBoolean fail, AtomicInteger reads) {
        return (ITx)Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ITx.class}, (proxy, method, args) -> {
            if (method.getName().equals("getAttributes")) {
                reads.incrementAndGet();
                if (fail.get()) throw new IllegalStateException("broken details");
                return List.of();
            }
            if (method.getName().endsWith("Relations")) return List.of();
            return null;
        });
    }
    private void publish() throws Exception {
        Runnable callback = callbacks.poll(5, TimeUnit.SECONDS);
        assertNotNull("Worker did not complete", callback);
        callback.run();
    }
    @Test public void distinguishesFailureFromAnEmptySuccessAndCanRetry() throws Exception {
        AtomicBoolean fail = new AtomicBoolean(true);
        AtomicInteger reads = new AtomicInteger();
        ITx tx = transaction(fail, reads);
        try (AsyncTransactionData data = new AsyncTransactionData(callbacks::add, changed -> {})) {
            assertEquals(State.LOADING, data.get(tx).state());
            publish();
            assertEquals(State.FAILED, data.get(tx).state());
            assertEquals("broken details", data.get(tx).failure().getMessage());
            assertFalse(data.isReady(tx));
            assertEquals(1, reads.get());
            fail.set(false);
            assertEquals(State.LOADING, data.retry(tx).state());
            publish();
            assertEquals(State.READY, data.get(tx).state());
            assertTrue(data.isReady(tx));
            assertTrue(data.get(tx).attributes().isEmpty());
            assertNull(data.get(tx).failure());
            assertEquals(2, reads.get());
        }
    }
    @Test public void failedReadsRespectTheSameCacheLimitAsSuccesses() throws Exception {
        AtomicBoolean fail = new AtomicBoolean(true);
        AtomicInteger reads = new AtomicInteger();
        ITx first = transaction(fail, reads), last = null;
        try (AsyncTransactionData data = new AsyncTransactionData(callbacks::add, changed -> {})) {
            data.get(first); publish();
            for (int i = 0; i < 512; i++) {
                last = transaction(fail, reads);
                data.get(last); publish();
            }
            assertEquals(State.FAILED, data.get(last).state());
            assertEquals(State.LOADING, data.get(first).state());
            publish();
            assertEquals(514, reads.get());
        }
    }
    @Test public void closeRejectsAlreadyQueuedCompletions() throws Exception {
        ITx tx = transaction(new AtomicBoolean(false), new AtomicInteger());
        AtomicInteger changes = new AtomicInteger();
        AsyncTransactionData data = new AsyncTransactionData(callbacks::add, changed -> changes.incrementAndGet());
        data.get(tx);
        Runnable callback = callbacks.poll(5, TimeUnit.SECONDS);
        assertNotNull(callback);
        data.close(); callback.run();
        assertFalse(data.isReady(tx));
        assertEquals(0, changes.get());
    }
}
