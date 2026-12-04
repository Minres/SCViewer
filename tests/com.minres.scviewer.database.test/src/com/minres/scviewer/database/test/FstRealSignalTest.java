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
import org.junit.Test;
import com.minres.scviewer.database.*;
import com.minres.scviewer.database.internal.WaveformDb;

public class FstRealSignalTest {
    @Test public void realTypesAndAliasesExposeMetadataWithoutLoadingEvents() throws Exception {
        IWaveformDbLoader loader = WaveformDb.getLoaders().stream()
                .filter(factory -> factory.getClass().getName().endsWith(".fst.FstDbLoaderFactory"))
                .findFirst().orElseThrow().getLoader();
        try {
            Class<?> type = loader.getClass().getClassLoader().loadClass("com.minres.scviewer.database.fst.FstSignal");
            var constructor = type.getConstructor(loader.getClass(), int.class, String.class, int.class, int.class, int.class);
            for (int kind : new int[]{3, 4, 20, 29}) {
                IWaveform signal = (IWaveform) constructor.newInstance(loader, 1, "real", kind, 2, 64);
                IWaveform alias = (IWaveform) type.getConstructor(type, int.class, String.class).newInstance(signal, 2, "alias");
                // The loader has no open recording: metadata access must not try to read events.
                assertFalse(signal.isBitVector());
                assertFalse(alias.isBitVector());
                assertEquals(64, signal.getWidth());
                assertEquals(DirectionType.OUTPUT, signal.getDirection());
            }
        } finally { loader.dispose(); }
    }
}
