/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.database.test;

import static org.junit.Assert.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import com.minres.scviewer.database.*;
import com.minres.scviewer.database.internal.WaveformDb;

public class LoaderCancellationTest {
    @Test public void initialLoadersPropagateCancellationAndCanBeReopened() throws Exception {
        String[][] inputs = {{".text.TextDbLoaderFactory", "my_db.txlog"},
                {".ftr.FtrDbLoaderFactory", "my_db.ftr"}, {".fst.FstDbLoaderFactory", "my_db.fst"}};
        for (String[] input : inputs) {
            IWaveformDbLoader loader = WaveformDb.getLoaders().stream()
                    .filter(factory -> factory.getClass().getName().endsWith(input[0]))
                    .findFirst().orElseThrow().getLoader();
            AtomicInteger checks = new AtomicInteger();
            try {
                try {
                    ReadCancellation.with(() -> checks.incrementAndGet() > 3, () -> {
                        try { loader.load(TxTestSupport.input(input[1])); }
                        catch (InputFormatException e) { throw new AssertionError("Cancellation became a format error: " + input[1], e); }
                        return null;
                    });
                    fail("Expected cancellation: " + input[1]);
                } catch (CancellationException expected) { }
                loader.dispose();
                loader.load(TxTestSupport.input(input[1]));
                assertFalse(input[1], loader.getAllWaves().isEmpty());
            } finally { loader.dispose(); }
        }
    }
}
