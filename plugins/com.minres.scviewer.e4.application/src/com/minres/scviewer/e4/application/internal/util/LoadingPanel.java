/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.util;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

/** Replaces interactive content with a grey loading message on the UI thread. */
public final class LoadingPanel {
    private final Composite container;
    private final Composite content;
    private final Composite message;
    private final StackLayout layout = new StackLayout();

    public LoadingPanel(Composite parent, String text) {
        parent.setLayout(new FillLayout());
        container = new Composite(parent, SWT.NONE);
        container.setLayout(layout);
        content = new Composite(container, SWT.NONE);
        content.setLayout(new FillLayout());
        message = new Composite(container, SWT.NONE);
        message.setLayout(new GridLayout());
        message.setBackground(parent.getDisplay().getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));
        Label label = new Label(message, SWT.CENTER);
        label.setBackground(message.getBackground());
        label.setText(text);
        label.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
        layout.topControl = content;
    }

    public Composite content() {
        return content;
    }

    public void setLoading(boolean loading) {
        if (container.isDisposed()) return;
        content.setEnabled(!loading);
        layout.topControl = loading ? message : content;
        container.layout();
    }
}
