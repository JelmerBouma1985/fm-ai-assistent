package com.github.fmaiassistent.linux.scouting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Uses the running game's Wine installation and prefix, never a new/default prefix. */
record ProtonEnvironment(Path wine, Path prefix, Map<String, String> display) {
    static ProtonEnvironment detect(int pid) throws IOException {
        byte[] bytes;
        try (var input = Files.newInputStream(Path.of("/proc", Integer.toString(pid), "environ"))) {
            bytes = input.readNBytes(262_145);
        }
        if (bytes.length > 262_144) throw new IOException("FM's environment exceeds its size limit");
        return from(parse(bytes));
    }

    static Map<String, String> parse(byte[] bytes) {
        Map<String, String> values = new HashMap<>();
        for (String entry : new String(bytes, StandardCharsets.UTF_8).split("\0")) {
            int equals = entry.indexOf('=');
            if (equals > 0) values.put(entry.substring(0, equals), entry.substring(equals + 1));
        }
        return values;
    }

    static ProtonEnvironment from(Map<String, String> values) throws IOException {
        String prefix = System.getProperty("fmaiassistent.scouting.wineprefix", values.getOrDefault("WINEPREFIX", ""));
        String override = System.getProperty("fmaiassistent.scouting.wine", "");
        Path wine = override.isBlank() ? null : Path.of(override);
        if (wine == null) {
            for (String directory : values.getOrDefault("PATH", "").split(":")) {
                if (directory.isBlank() || !Path.of(directory).isAbsolute()) continue;
                Path candidate = Path.of(directory).resolve("wine");
                if (Files.isExecutable(candidate) && Files.isRegularFile(candidate)) { wine = candidate; break; }
            }
        }
        if (prefix.isBlank() || !Path.of(prefix).isAbsolute() || !Files.isDirectory(Path.of(prefix))
                || wine == null || !wine.isAbsolute() || !Files.isRegularFile(wine) || !Files.isExecutable(wine)) {
            throw new IOException("Cannot locate FM's Proton/Wine installation and prefix. Set "
                    + "-Dfmaiassistent.scouting.wine=/path/to/proton/files/bin/wine and "
                    + "-Dfmaiassistent.scouting.wineprefix=/path/to/compatdata/4530370/pfx");
        }
        Map<String, String> display = new HashMap<>();
        for (String key : new String[]{"DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "XDG_RUNTIME_DIR",
                "WINEESYNC", "WINEFSYNC"}) {
            if (values.containsKey(key)) display.put(key, values.get(key));
        }
        return new ProtonEnvironment(wine, Path.of(prefix), Map.copyOf(display));
    }

    ProcessBuilder command(Path helper) {
        ProcessBuilder builder = new ProcessBuilder(wine.toString(), "Z:" + helper.toAbsolutePath().toString().replace('/', '\\'));
        var env = builder.environment();
        // A caller may itself have a different Wine installation configured.
        env.remove("WINELOADER");
        env.remove("WINESERVER");
        env.putAll(display);
        env.put("WINEPREFIX", prefix.toString());
        env.put("WINEDEBUG", "-all");
        Path server = wine.getParent().resolve("wineserver");
        if (Files.isExecutable(server)) env.put("WINESERVER", server.toString());
        return builder.redirectError(ProcessBuilder.Redirect.DISCARD);
    }
}
