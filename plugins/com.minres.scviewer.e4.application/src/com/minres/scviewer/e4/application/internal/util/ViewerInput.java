/*******************************************************************************
 * Copyright (c) 2026 MINRES Technologies GmbH and others.
 *
 * SPDX-License-Identifier: EPL-1.0
 *
 * Contributors:
 *     MINRES Technologies GmbH - initial API and implementation
 *******************************************************************************/
package com.minres.scviewer.e4.application.internal.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/** Resolves explicit recordings or the recordings referenced by a config-only open. */
public record ViewerInput(List<File> files, String config) {
    public ViewerInput { files = List.copyOf(files); }

    /** File and settings access belongs on a worker thread. */
    public static ViewerInput resolve(List<String> input, String config) throws IOException {
        if (input.size() == 1 && (config == null || config.isBlank())
                && input.get(0).toLowerCase(Locale.ROOT).endsWith(".scview")) {
            config = input.get(0);
            input = List.of();
        }
        String settings = config == null || config.isBlank() ? ""
                : Path.of(config).toAbsolutePath().normalize().toString();
        List<File> files;
        if (input.isEmpty() && !settings.isEmpty()) {
            Path path = Path.of(settings);
            files = ViewerSettings.read(path).files().stream()
                    .map(file -> {
                        if (file.isAbsolute()) return file;
                        File relative = path.getParent().resolve(file.toPath()).toFile();
                        // Older configs may contain paths relative to the launch directory.
                        return relative.exists() ? relative : file;
                    })
                    .toList();
        } else {
            files = input.stream().map(File::new).toList();
        }
        files = files.stream().filter(File::exists)
                .map(file -> file.isFile() && "CURRENT".equals(file.getName()) ? file.getAbsoluteFile().getParentFile() : file)
                .map(file -> file.toPath().toAbsolutePath().normalize().toFile()).distinct().toList();
        if (input.isEmpty() && !settings.isEmpty() && files.isEmpty())
            throw new IllegalArgumentException("No existing database files are referenced by " + settings);
        return new ViewerInput(files, settings);
    }
}
