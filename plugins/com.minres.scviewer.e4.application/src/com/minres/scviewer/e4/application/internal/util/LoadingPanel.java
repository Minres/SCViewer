/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.util;

import org.eclipse.jface.dialogs.ProgressIndicator;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Label;

/** Replaces interactive content with a grey loading message on the UI thread. */
public final class LoadingPanel {
    private final Composite container;
    private final Composite content;
    private final Composite message;
    private final ProgressIndicator progress;
    private final StackLayout layout = new StackLayout();
    private boolean loading;

    public LoadingPanel(Composite parent, String text) {
        parent.setLayout(new FillLayout());
        container = new Composite(parent, SWT.NONE);
        container.setLayout(layout);
        content = new Composite(container, SWT.NONE);
        content.setLayout(new FillLayout());
        message = new Composite(container, SWT.NONE);
        message.setLayout(new GridLayout());
        message.setBackground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));
        message.setBackgroundMode(SWT.INHERIT_DEFAULT);

        Composite card = new Composite(message, SWT.NONE);
        GridLayout cardLayout = new GridLayout();
        cardLayout.marginWidth = 24;
        cardLayout.marginHeight = 24;
        cardLayout.verticalSpacing = 12;
        card.setLayout(cardLayout);
        card.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));

        Canvas waveform = new Canvas(card, SWT.NO_FOCUS);
        waveform.setLayoutData(new GridData(72, 36));
        ((GridData) waveform.getLayoutData()).horizontalAlignment = SWT.CENTER;
        waveform.addPaintListener(event -> {
            event.gc.setAntialias(SWT.ON);
            event.gc.setForeground(waveform.getDisplay().getSystemColor(SWT.COLOR_LINK_FOREGROUND));
            event.gc.setLineWidth(3);
            event.gc.drawPolyline(new int[] {3, 24, 15, 24, 15, 10, 29, 10, 29, 26,
                    43, 26, 43, 10, 57, 10, 57, 24, 69, 24});
        });

        Label label = new Label(card, SWT.CENTER);
        label.setFont(JFaceResources.getFontRegistry().getBold(JFaceResources.DEFAULT_FONT));
        label.setText(text);
        label.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false));

        Label detail = new Label(card, SWT.CENTER);
        detail.setText("Preparing waveforms for display");
        detail.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false));

        progress = new ProgressIndicator(card, SWT.NONE);
        GridData progressData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        progressData.widthHint = 220;
        progress.setLayoutData(progressData);
        layout.topControl = content;
    }

    public Composite content() {
        return content;
    }

    public void setLoading(boolean loading) {
        if (container.isDisposed() || this.loading == loading) return;
        this.loading = loading;
        if (loading) progress.beginAnimatedTask();
        else progress.done();
        content.setEnabled(!loading);
        layout.topControl = loading ? message : content;
        container.layout();
    }
}
