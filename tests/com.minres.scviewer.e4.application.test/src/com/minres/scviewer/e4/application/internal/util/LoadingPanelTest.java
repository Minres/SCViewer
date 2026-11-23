/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.util;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.junit.Test;

public class LoadingPanelTest {
    @Test
    public void loadingBlocksInteractionAndRestoresContentForRepeatedLoads() {
        assumeTrue("GTK integration test requires DISPLAY", !"gtk".equals(SWT.getPlatform())
                || System.getenv("DISPLAY") != null);
        Display display = new Display();
        Shell shell = new Shell(display);
        try {
            LoadingPanel panel = new LoadingPanel(shell, "Loading files\u2026");
            Composite content = panel.content();
            Button control = new Button(content, SWT.PUSH);
            shell.setSize(600, 400);
            shell.open();
            assertTrue(control.isVisible());
            for (int i = 0; i < 2; i++) {
                panel.setLoading(true);
                assertFalse(control.isEnabled());
                assertFalse(control.isVisible());
                Composite message = (Composite) content.getParent().getChildren()[1];
                Label label = (Label) message.getChildren()[0];
                assertTrue(label.isVisible());
                assertEquals("Loading files\u2026", label.getText());
                assertEquals(display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND), message.getBackground());
                assertTrue(label.getBounds().width > 0);
                panel.setLoading(false);
                assertTrue(control.isEnabled());
                assertTrue(control.isVisible());
                assertFalse(label.isVisible());
            }
            shell.dispose();
            panel.setLoading(false);
        } finally {
            if (!shell.isDisposed()) shell.dispose();
            display.dispose();
        }
    }
}
