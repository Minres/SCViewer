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
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;
import com.minres.scviewer.database.*;
import com.minres.scviewer.database.internal.WaveformDb;

public class VcdLoadingTest {
    private IWaveformDbLoader loader() {
        return WaveformDb.getLoaders().stream()
                .filter(factory -> factory.getClass().getName().endsWith(".vcd.VCDDbLoaderFactory"))
                .findFirst().orElseThrow().getLoader();
    }
    private String recording(String scale, String time) {
        return "$timescale " + scale + " $end\n$scope module top $end\n$var wire 1 ! a $end\n"
                + "$upscope $end\n$enddefinitions $end\n#0\n0!\n#" + time + "\n1!\n";
    }
    private Path input(String content, boolean gzip) throws IOException {
        Path file = Files.createTempFile("scviewer-vcd-", gzip ? ".vcd.gz" : ".vcd");
        try (OutputStream raw = Files.newOutputStream(file);
                OutputStream output = gzip ? new GZIPOutputStream(raw) : raw) {
            output.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }
    @Test public void convertsAllUnitsAndMultipliersForPlainAndCompressedRecordings() throws Exception {
        String[] units = {"fs", "ps", "ns", "us", "ms", "s"};
        long factor = 1;
        for (String unit : units) {
            for (int multiplier : new int[]{1, 10, 100}) {
                for (boolean gzip : new boolean[]{false, true}) {
                    Path file = input(recording(multiplier + " " + unit, "7"), gzip);
                    IWaveformDbLoader loader = loader();
                    try {
                        loader.load(file.toFile());
                        assertEquals(multiplier + unit, 7 * multiplier * factor, loader.getMaxTime());
                        assertEquals("1", loader.getAllWaves().iterator().next().getEvents()
                                .floorEntry(7 * multiplier * factor).events[0].toString());
                    } finally { loader.dispose(); Files.delete(file); }
                }
            }
            factor *= 1000;
        }
    }
    @Test public void acceptsCompactTimescaleAndRejectsOverflowAndMalformedInput() throws Exception {
        Path compact = input(recording("10ns", "1"), false);
        IWaveformDbLoader loader = loader();
        try { loader.load(compact.toFile()); assertEquals(10000000, loader.getMaxTime()); }
        finally { loader.dispose(); Files.delete(compact); }
        for (String content : new String[]{recording("1 ns", Long.toString(Long.MAX_VALUE)),
                recording("2 ns", "1"), "$comment unfinished", "$timescale 1 ns"}) {
            Path file = input(content, false);
            try {
                loader.load(file.toFile()); fail("Expected a format error");
            } catch (InputFormatException expected) { assertNotNull(expected.getCause()); }
            finally { loader.dispose(); Files.delete(file); }
        }
    }
    @Test public void cancellationDuringParsingPropagatesAndLoaderCanBeReused() throws Exception {
        Path file = input(recording("1 ns", "1") + "#2\n0!\n".repeat(10000), true);
        IWaveformDbLoader loader = loader();
        AtomicInteger checks = new AtomicInteger();
        try {
            try {
                ReadCancellation.with(() -> checks.incrementAndGet() > 100, () -> {
                    try { loader.load(file.toFile()); }
                    catch (InputFormatException e) { throw new AssertionError("Cancellation became a format error", e); }
                    return null;
                });
                fail("Expected cancellation");
            } catch (CancellationException expected) { }
            loader.dispose();
            loader.load(file.toFile());
            assertEquals(2000000, loader.getMaxTime());
        } finally { loader.dispose(); Files.delete(file); }
    }
    @Test public void repeatedLoadsDoNotRetainFileDescriptors() throws Exception {
        Path descriptors = Path.of("/proc/self/fd");
        org.junit.Assume.assumeTrue(Files.isDirectory(descriptors));
        Path file = input(recording("1 ns", "1"), true);
        IWaveformDbLoader loader = loader();
        try {
            loader.load(file.toFile()); // Initialize classes before counting descriptors.
            long before;
            try (var entries = Files.list(descriptors)) { before = entries.count(); }
            for (int i = 0; i < 64; i++) loader.load(file.toFile());
            long after;
            try (var entries = Files.list(descriptors)) { after = entries.count(); }
            assertTrue("VCD streams retained: " + (after - before), after <= before + 4);
        } finally { loader.dispose(); Files.delete(file); }
    }
}
