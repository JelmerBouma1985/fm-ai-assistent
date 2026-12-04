package com.github.fmaiassistent.desktop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.awt.AWTError;
import java.net.URI;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Platform;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

final class BrowserLauncher {
    private static final Logger log = LoggerFactory.getLogger(BrowserLauncher.class);

    private final UriOpener opener;
    private final AtomicBoolean startupOpenAttempted = new AtomicBoolean();

    BrowserLauncher() {
        this(BrowserLauncher::browseWithDesktop);
    }

    BrowserLauncher(UriOpener opener) {
        this.opener = opener;
    }

    void openAtStartup(URI uri) {
        if (startupOpenAttempted.compareAndSet(false, true)) {
            open(uri);
        }
    }

    void open(URI uri) {
        try {
            opener.open(uri);
            log.info("Opened desktop application in the default browser: {}", uri);
        } catch (Exception | AWTError exception) {
            log.warn("Could not open the default browser. Open {} manually: {}",
                    uri, message(exception));
        }
    }

    private static void browseWithDesktop(URI uri) throws Exception {
        if (Platform.isWindows()) {
            browseWithWindowsShell(uri, Path.of(System.getProperty("user.home")).toAbsolutePath(),
                    Native.load("shell32", WindowsShell.class, W32APIOptions.UNICODE_OPTIONS));
            return;
        }
        if (!Desktop.isDesktopSupported()) {
            throw new UnsupportedOperationException("Java Desktop integration is unavailable");
        }
        Desktop desktop = Desktop.getDesktop();
        if (!desktop.isSupported(Desktop.Action.BROWSE)) {
            throw new UnsupportedOperationException("The BROWSE desktop action is unavailable");
        }
        desktop.browse(uri);
    }

    static void browseWithWindowsShell(URI uri, Path workingDirectory, WindowsShell shell) throws IOException {
        // Desktop.browse inherits the app-image working directory. A newly started
        // browser can retain it after app shutdown, preventing Windows updater renames.
        Pointer result = shell.ShellExecuteW(null, "open", uri.toASCIIString(), null,
                workingDirectory.toString(), 1);
        long code = Pointer.nativeValue(result);
        if (code <= 32) throw new IOException("Windows could not open the default browser (ShellExecute error " + code + ")");
    }

    public interface WindowsShell extends StdCallLibrary {
        Pointer ShellExecuteW(Pointer window, String operation, String file, String parameters, String directory, int show);
    }

    private static String message(Throwable throwable) {
        String message = throwable.getMessage();
        return message == null || message.isBlank() ? throwable.getClass().getSimpleName() : message;
    }

    @FunctionalInterface
    interface UriOpener {
        void open(URI uri) throws Exception;
    }
}
