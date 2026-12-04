package com.github.fmaiassistent.desktop;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.file.Path;
import java.io.IOException;
import com.sun.jna.Pointer;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BrowserLauncherTest {
    @Test
    void windowsBrowserUsesExplicitDirectoryOutsideInstallation() throws Exception {
        URI uri = URI.create("http://127.0.0.1:8080/");
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath();
        AtomicInteger calls = new AtomicInteger();
        BrowserLauncher.browseWithWindowsShell(uri, home, (window, operation, file, parameters, directory, show) -> {
            calls.incrementAndGet();
            assertThat(window).isNull();
            assertThat(operation).isEqualTo("open");
            assertThat(file).isEqualTo(uri.toASCIIString());
            assertThat(parameters).isNull();
            assertThat(directory).isEqualTo(home.toString());
            assertThat(show).isEqualTo(1);
            return Pointer.createConstant(33);
        });
        assertThat(calls).hasValue(1);
    }

    @Test
    void windowsShellFailureIsReported() {
        for (long error : new long[]{0, 2, 5, 31, 32}) {
            assertThatThrownBy(() -> BrowserLauncher.browseWithWindowsShell(
                    URI.create("http://127.0.0.1:8080/"), Path.of(System.getProperty("user.home")),
                    (window, operation, file, parameters, directory, show) -> Pointer.createConstant(error)))
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("ShellExecute error " + error);
        }
    }

    @Test
    void startupOpenIsIdempotentButManualOpenCanRetry() {
        AtomicInteger opens = new AtomicInteger();
        BrowserLauncher browser = new BrowserLauncher(ignored -> opens.incrementAndGet());
        URI uri = URI.create("http://127.0.0.1:8080/");

        browser.openAtStartup(uri);
        browser.openAtStartup(uri);
        browser.open(uri);

        assertThat(opens).hasValue(2);
    }

    @Test
    void browserFailureDoesNotEscape() {
        BrowserLauncher browser = new BrowserLauncher(ignored -> {
            throw new UnsupportedOperationException("no desktop");
        });

        assertThatCode(() -> browser.open(URI.create("http://127.0.0.1:8080/")))
                .doesNotThrowAnyException();
    }
}
