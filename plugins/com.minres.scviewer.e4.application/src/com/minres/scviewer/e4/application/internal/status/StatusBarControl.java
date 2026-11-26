/*******************************************************************************
 * Copyright (c) 2015-2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.status;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.core.runtime.jobs.ProgressProvider;
import org.eclipse.e4.core.di.annotations.Optional;
import org.eclipse.e4.ui.di.UIEventTopic;
import org.eclipse.e4.ui.di.UISynchronize;
import org.eclipse.e4.ui.model.application.ui.menu.MToolControl;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.jface.action.StatusLineManager;
import org.eclipse.swt.widgets.Composite;
import org.osgi.service.prefs.PreferencesService;

import com.minres.scviewer.e4.application.AppModelId;

/**
 * The Class StatusBarControl.
 */
public class StatusBarControl {

	/** The Constant STATUS_UPDATE. */
	public static final String STATUS_UPDATE="StatusUpdate"; //$NON-NLS-1$

	/** The model service. */
	@Inject	EModelService modelService;

	/** The osgi preverences. */
	@Inject	@Optional PreferencesService osgiPreverences;

	/** The manager. */
	protected StatusLineManager manager;

	/** The monitor. */
	private final java.util.Set<JobProgress> monitors = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicBoolean updatePending = new java.util.concurrent.atomic.AtomicBoolean();
    private static StatusBarControl providerOwner;
    private volatile boolean disposed;
    private org.eclipse.swt.widgets.Display display;
    private IProgressMonitor progressMonitor;
    private boolean progressStarted;
    private int displayedWork;
    private int displayedTotal;
	
	/**
	 * Instantiates a new status bar control.
	 *
	 * @param sync the sync
	 */
	@Inject
	public StatusBarControl(UISynchronize sync) {
		manager = new StatusLineManager();
		manager.update(true);
	}

	/**
	 * Creates the widget.
	 *
	 * @param parent the parent
	 * @param toolControl the tool control
	 */
	@PostConstruct
	void createWidget(Composite parent, MToolControl toolControl) {
		if (toolControl.getElementId().equals(AppModelId.TOOLCONTROL_ORG_ECLIPSE_UI_STATUSLINE)) { //$NON-NLS-1$
			createStatusLine(parent, toolControl);
		} else if (toolControl.getElementId().equals(AppModelId.TOOLCONTROL_ORG_ECLIPSE_UI_HEAPSTATUS)) { //$NON-NLS-1$
			new HeapStatus(parent, osgiPreverences.getSystemPreferences());
		}
	}

	/**
	 * Destroy.
	 */
	@PreDestroy
	void destroy() {
        disposed = true;
        if (providerOwner == this) {
            Job.getJobManager().setProgressProvider(null);
            providerOwner = null;
        }
        monitors.clear();
        progressMonitor = null;
		if (manager != null) {
			manager.dispose();
			manager = null;
		}
	}

	/**
	 * Creates the status line.
	 *
	 * @param parent the parent
	 * @param toolControl the tool control
	 */
	private void createStatusLine(Composite parent, MToolControl toolControl) {
		//		IEclipseContext context = modelService.getContainingContext(toolControl);
		manager.createControl(parent);
        display = parent.getDisplay();
        manager.setCancelEnabled(false);
        providerOwner = this;
        Job.getJobManager().setProgressProvider(new ProgressProvider() {
            @Override public IProgressMonitor createMonitor(Job job) {
                JobProgress monitor = new JobProgress(StatusBarControl.this::requestProgressUpdate);
                if (disposed) return monitor;
                monitors.add(monitor);
                job.addJobChangeListener(new JobChangeAdapter() {
                    @Override public void done(IJobChangeEvent event) {
                        monitors.remove(monitor);
                        requestProgressUpdate();
                        event.getJob().removeJobChangeListener(this);
                    }
                });
                return monitor;
            }
        });
	}

	/**
	 * Gets the status event.
	 *
	 * @param text the text
	 * @return the status event
	 */
	@Inject @Optional
	public void  getStatusEvent(@UIEventTopic(STATUS_UPDATE) String text) {
		if(manager!=null ){
			manager.setMessage(text);
		}
	} 

    private void requestProgressUpdate() {
        if (disposed || !updatePending.compareAndSet(false, true)) return;
        com.minres.scviewer.database.ui.UiDispatch.async(display, () -> {
            updatePending.set(false);
            if (disposed || manager == null || manager.getControl().isDisposed()) return;
            updateProgress(monitors.stream().map(JobProgress::snapshot).filter(p -> !p.done())
                    .sorted(java.util.Comparator.comparing(JobProgress.Snapshot::name)).toList());
        });
    }

    /** Apply one aggregate snapshot on the UI thread without restarting each update. */
    void updateProgress(java.util.List<JobProgress.Snapshot> snapshots) {
        // JFace returns a fresh stateful wrapper on every getProgressMonitor() call.
        if (progressMonitor == null) progressMonitor = manager.getProgressMonitor();
        IProgressMonitor bar = progressMonitor;
        if (snapshots.isEmpty()) {
            if (progressStarted) bar.done();
            progressStarted = false;
            displayedWork = 0;
            return;
        }
        String title = snapshots.get(0).name();
        if (snapshots.size() > 1) title += " (+" + (snapshots.size() - 1) + " tasks)";
        int total = snapshots.stream().anyMatch(p -> p.total() <= 0) ? IProgressMonitor.UNKNOWN : 1000;
        int work = total == IProgressMonitor.UNKNOWN ? 0 : (int) snapshots.stream()
                .mapToDouble(p -> Math.max(0, Math.min(1, p.work() / p.total())) * 1000).average().orElse(0);
        // A changed set of jobs can reduce aggregate progress or change its mode.
        if (progressStarted && (total != displayedTotal || work < displayedWork)) {
            bar.done();
            progressStarted = false;
        }
        if (!progressStarted) {
            bar.beginTask(title, total);
            progressStarted = true;
            displayedTotal = total;
            displayedWork = 0;
        } else {
            bar.setTaskName(title);
        }
        if (work > displayedWork) bar.worked(work - displayedWork);
        displayedWork = work;
    }
}
