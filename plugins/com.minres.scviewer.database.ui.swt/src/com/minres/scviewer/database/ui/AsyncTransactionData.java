/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.ui;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import com.minres.scviewer.database.ReadCancellation;
import com.minres.scviewer.database.WaveformAccess;
import com.minres.scviewer.database.tx.ITx;
import com.minres.scviewer.database.tx.ITxAttribute;
import com.minres.scviewer.database.tx.ITxRelation;

/** UI-owned, bounded snapshots. Accessors never call recording code on the UI thread. */
public final class AsyncTransactionData implements AutoCloseable {
    public enum State { LOADING, READY, FAILED }
    public record Snapshot(List<ITxAttribute> attributes, List<ITxRelation> incoming, List<ITxRelation> outgoing,
            State state, RuntimeException failure) {
        public Snapshot(List<ITxAttribute> attributes, List<ITxRelation> incoming, List<ITxRelation> outgoing) {
            this(attributes, incoming, outgoing, State.READY, null);
        }
    }
    private static final Snapshot EMPTY = new Snapshot(List.of(), List.of(), List.of(), State.LOADING, null);
    private final Map<ITx, Snapshot> values = new IdentityHashMap<>();
    private final Map<ITx, Job> jobs = new IdentityHashMap<>();
    private final java.util.ArrayDeque<ITx> order = new java.util.ArrayDeque<>();
    private final boolean relations;
    private final Consumer<Runnable> dispatch;
    private final Consumer<ITx> changed;
    private volatile boolean closed;
    public AsyncTransactionData(Consumer<Runnable> dispatch, Consumer<ITx> changed) {
        this(dispatch, changed, true);
    }
    public AsyncTransactionData(Consumer<Runnable> dispatch, Consumer<ITx> changed, boolean relations) {
        this.relations = relations;
        this.dispatch = dispatch; this.changed = changed;
    }
    public Snapshot get(ITx tx) {
        if (closed || tx == null) return EMPTY;
        Snapshot value = values.get(tx);
        if (value != null) return value;
        if (!jobs.containsKey(tx)) {
            Job job = new Job("Load transaction details") {
                @Override protected IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
                    try {
                        Snapshot loaded = ReadCancellation.with(() -> closed || monitor.isCanceled(),
                            () -> WaveformAccess.read(tx.getStream(), () -> new Snapshot(List.copyOf(tx.getAttributes()),
                                    relations ? List.copyOf(tx.getIncomingRelations()) : List.of(),
                                    relations ? List.copyOf(tx.getOutgoingRelations()) : List.of())));
                        dispatch.accept(() -> {
                            if (closed || jobs.get(tx) != this) return;
                            jobs.remove(tx);
                            cache(tx, loaded);
                            changed.accept(tx);
                        });
                        return Status.OK_STATUS;
                    } catch (java.util.concurrent.CancellationException e) {
                        dispatch.accept(() -> { if (!closed && jobs.get(tx) == this) jobs.remove(tx); });
                        return Status.CANCEL_STATUS;
                    } catch (RuntimeException e) {
                        dispatch.accept(() -> {
                            if (!closed && jobs.get(tx) == this) { jobs.remove(tx); cache(tx, new Snapshot(List.of(), List.of(), List.of(), State.FAILED, e)); changed.accept(tx); }
                        });
                        return new Status(IStatus.ERROR, "com.minres.scviewer.database.ui.swt", "Cannot load transaction details", e);
                    } finally { monitor.done(); }
                }
            };
            jobs.put(tx, job); job.setSystem(true); job.schedule();
        }
        return EMPTY;
    }
    private void cache(ITx tx, Snapshot snapshot) {
        if (values.size() >= 512) values.remove(order.removeFirst());
        values.put(tx, snapshot);
        order.addLast(tx);
    }
    public boolean isReady(ITx tx) {
        Snapshot value = values.get(tx);
        return value != null && value.state() == State.READY;
    }
    /** Retry a failed read on the owning UI thread. Pending and successful reads are preserved. */
    public Snapshot retry(ITx tx) {
        Snapshot value = values.get(tx);
        if (value != null && value.state() == State.FAILED) {
            values.remove(tx);
            order.removeIf(entry -> entry == tx);
        }
        return get(tx);
    }
    @Override public void close() {
        closed = true;
        jobs.values().forEach(Job::cancel);
        jobs.clear(); values.clear(); order.clear();
    }
}
