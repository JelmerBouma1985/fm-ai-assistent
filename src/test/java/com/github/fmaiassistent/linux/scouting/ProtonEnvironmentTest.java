package com.github.fmaiassistent.linux.scouting;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledOnOs(OS.LINUX)
class ProtonEnvironmentTest {
    @TempDir Path directory;

    @Test
    void selectsGamesWineAndPrefixWithSpacesWithoutShellParsing() throws Exception {
        Path bin = Files.createDirectories(directory.resolve("Proton - Experimental/files/bin"));
        Path wine = executable(bin.resolve("wine"));
        Path server = executable(bin.resolve("wineserver"));
        Path prefix = Files.createDirectories(directory.resolve("compatdata/4530370/pfx"));
        byte[] environment = ("WINEPREFIX=" + prefix + "\0PATH=relative:/missing:" + bin
                + ":/usr/bin\0DISPLAY=:5\0SECRET=must-not-be-copied\0XAUTHORITY=/tmp/auth=one\0")
                .getBytes(StandardCharsets.UTF_8);
        var detected = ProtonEnvironment.from(ProtonEnvironment.parse(environment));
        var command = detected.command(Path.of("/tmp/helper with spaces.exe"));
        assertThat(command.command()).containsExactly(wine.toString(), "Z:\\tmp\\helper with spaces.exe");
        assertThat(command.environment()).containsEntry("WINEPREFIX", prefix.toString())
                .containsEntry("WINESERVER", server.toString()).containsEntry("DISPLAY", ":5")
                .containsEntry("XAUTHORITY", "/tmp/auth=one").doesNotContainKey("SECRET");
    }

    @Test
    void refusesToFallBackToASeparateDefaultWinePrefix() {
        assertThatThrownBy(() -> ProtonEnvironment.from(Map.of("PATH", "/usr/bin")))
                .isInstanceOf(IOException.class).hasMessageContaining("fmaiassistent.scouting.wineprefix");
    }

    @Test
    void explicitPathsOverrideDetectedInstallation() throws Exception {
        Path wine = executable(directory.resolve("custom-wine"));
        Path prefix = Files.createDirectories(directory.resolve("custom-prefix"));
        try {
            System.setProperty("fmaiassistent.scouting.wine", wine.toString());
            System.setProperty("fmaiassistent.scouting.wineprefix", prefix.toString());
            var environment = ProtonEnvironment.from(Map.of("WINEPREFIX", "/missing", "PATH", "/missing"));
            assertThat(environment.wine()).isEqualTo(wine);
            assertThat(environment.prefix()).isEqualTo(prefix);
        } finally {
            System.clearProperty("fmaiassistent.scouting.wine");
            System.clearProperty("fmaiassistent.scouting.wineprefix");
        }
    }

    private Path executable(Path path) throws IOException {
        Files.writeString(path, "test fixture");
        assertThat(path.toFile().setExecutable(true)).isTrue();
        return path;
    }
}
