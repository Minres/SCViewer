/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.status;

import static org.junit.Assert.*;

import java.util.List;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.action.StatusLineManager;
import org.junit.Test;

public class StatusBarControlTest {
    private static class Monitor extends NullProgressMonitor {
        int starts, finishes, work, total;
        String name;
        boolean active;

        @Override public void beginTask(String name, int total) {
            assertFalse("A progress update must not restart an active task", active);
            active = true;
            starts++;
            this.name = name;
            this.total = total;
            work = 0;
        }
        @Override public void setTaskName(String name) { this.name = name; }
        @Override public void worked(int work) {
            assertTrue(active);
            assertTrue("Progress increments must not be negative", work >= 0);
            this.work += work;
        }
        @Override public void done() {
            assertTrue("Only finish a started task", active);
            active = false;
            finishes++;
        }
    }

    private StatusBarControl control(Monitor monitor) {
        StatusBarControl control = new StatusBarControl(null);
        control.manager = new StatusLineManager() {
            private boolean requested;
            @Override public IProgressMonitor getProgressMonitor() {
                assertFalse("Keep the same JFace progress wrapper across updates and completion", requested);
                requested = true;
                return monitor;
            }
        };
        return control;
    }

    private JobProgress.Snapshot progress(String name, int total, double work) {
        return new JobProgress.Snapshot(name, total, work, false);
    }

    @Test public void fileUpdatesAdvanceOneTaskAndCompletionClearsIt() {
        Monitor monitor = new Monitor();
        StatusBarControl control = control(monitor);
        try {
            control.updateProgress(List.of());
            control.updateProgress(List.of(progress("first.vcd", 4, 0)));
            control.updateProgress(List.of(progress("first.vcd", 4, 1)));
            control.updateProgress(List.of(progress("second.vcd", 4, 2)));
            control.updateProgress(List.of(progress("second.vcd", 4, 2)));
            assertEquals(1, monitor.starts);
            assertEquals(500, monitor.work);
            assertEquals("second.vcd", monitor.name);
            control.updateProgress(List.of());
            control.updateProgress(List.of());
            assertEquals(1, monitor.finishes);
            assertFalse(monitor.active);
            control.updateProgress(List.of(progress("reload.vcd", 1, 0)));
            assertEquals(2, monitor.starts);
            assertEquals(0, monitor.work);
        } finally { control.destroy(); }
    }

    @Test public void concurrentJobsAndUnknownProgressHaveValidMonitorLifecycles() {
        Monitor monitor = new Monitor();
        StatusBarControl control = control(monitor);
        try {
            control.updateProgress(List.of(progress("first.vcd", 4, 3)));
            control.updateProgress(List.of(progress("first.vcd", 4, 3), progress("second.vcd", 4, 1)));
            assertEquals(500, monitor.work);
            assertEquals("first.vcd (+1 tasks)", monitor.name);
            control.updateProgress(List.of(progress("indexing", IProgressMonitor.UNKNOWN, 0)));
            assertEquals(IProgressMonitor.UNKNOWN, monitor.total);
            int starts = monitor.starts;
            control.updateProgress(List.of(progress("indexing", IProgressMonitor.UNKNOWN, 1)));
            assertEquals(starts, monitor.starts);
            control.updateProgress(List.of());
            assertFalse(monitor.active);
            assertEquals(monitor.starts, monitor.finishes);
        } finally { control.destroy(); }
    }
}
