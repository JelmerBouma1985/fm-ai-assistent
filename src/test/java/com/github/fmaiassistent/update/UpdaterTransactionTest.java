package com.github.fmaiassistent.update;

import com.github.fmaiassistent.update.helper.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class UpdaterTransactionTest {
    @TempDir Path temp;
    Path home, install, stage, backup, tx;
    Properties p;
    String id, os;
    @BeforeEach void setup() throws Exception {
        // Windows TEMP may use a junction or short path; match the helper's canonical-path contract.
        temp = temp.toRealPath();
        home = Files.createDirectory(temp.resolve("home")).toRealPath();
        install = temp.resolve("Installed app with spaces").toAbsolutePath();
        id = UUID.randomUUID().toString(); os = InstalledApplicationInfo.currentOs();
        tx = Files.createDirectories(home.resolve(".fm-ai-assistent/updater/" + id));
        stage = install.resolveSibling(install.getFileName() + ".update-" + id);
        backup = install.resolveSibling(install.getFileName() + ".backup-" + id);
        image(install, "2.1.0", os); image(stage, "2.1.1", os);
        Files.writeString(home.resolve(".fm-ai-assistent/settings.txt"), "keep");
        p = new Properties();
        p.setProperty("id", id); p.setProperty("install", install.toString()); p.setProperty("staged", stage.toString()); p.setProperty("backup", backup.toString());
        p.setProperty("state", "PREPARED"); p.setProperty("oldVersion", "2.1.0"); p.setProperty("newVersion", "2.1.1");
        p.setProperty("os", os); p.setProperty("game", "FM27");
        save();
    }
    static void image(Path root, String version, String os) throws IOException {
        Files.createDirectories(root.resolve(os.equals("windows") ? "runtime" : "lib/runtime"));
        Files.writeString(root.resolve(os.equals("windows") ? "runtime/release" : "lib/runtime/release"), "runtime fixture");
        Files.createDirectories(root.resolve("updater/runtime/bin"));
        Path launcher = ImageFiles.launcher(root, os); Files.createDirectories(launcher.getParent());
        Files.writeString(launcher, "fixture, not an executable");
        Files.writeString(root.resolve("updater/helper.jar"), "fixture");
        Files.writeString(root.resolve("updater/runtime/bin/" + (os.equals("windows") ? "java.exe" : "java")), "fixture");
        Path cfg = root.resolve(os.equals("linux") ? "lib/app/FM AI Assistent.cfg" : "app/FM AI Assistent.cfg");
        Files.createDirectories(cfg.getParent()); Files.writeString(cfg, "[Application]\napp.classpath=$APPDIR/fixture.jar\n[JavaOptions]\njava-options=-Djpackage.app-version=" + version + "\njava-options=-Xmx6g\n");
        Files.writeString(cfg.getParent().resolve("fixture.jar"), "fixture");
        Path jvm = root.resolve(os.equals("linux") ? "lib/runtime/lib/server/libjvm.so" : "runtime/bin/server/jvm.dll");
        Files.createDirectories(jvm.getParent()); Files.writeString(jvm, "fixture");
        Properties m = new Properties(); m.setProperty("applicationId", "fm-ai-assistent"); m.setProperty("distribution", "desktop");
        m.setProperty("version", version); m.setProperty("os", os); m.setProperty("arch", "x64"); m.setProperty("game", "FM27");
        ImageFiles.store(root.resolve("app-update.properties"), m);
    }
    void save() throws IOException { ImageFiles.store(tx.resolve("transaction.properties"), p); }
    InstallationTransaction transaction() throws IOException { return new InstallationTransaction(tx, home, 100); }
    @Test void shutdownAcknowledgementSurvivesLastApplicationThreadExiting() throws Exception {
        Process child = fixture("shutdown");
        try {
            assertTrue(child.waitFor(10, java.util.concurrent.TimeUnit.SECONDS), "Shutdown process did not finish");
            assertEquals(0, child.exitValue());
            assertTrue(Files.isRegularFile(tx.resolve("clean-shutdown")),
                    "JVM exited before the database shutdown acknowledgement was written");
        } finally {
            child.destroyForcibly();
            child.waitFor();
        }
    }
    @Test void occupiedOriginalPortStopsUpdateBeforeReplacingImage() throws Exception {
        try (var occupied = new java.net.ServerSocket(0)) {
            p.setProperty("serverPort", Integer.toString(occupied.getLocalPort()));
            save();
            Files.createFile(tx.resolve("clean-shutdown"));
            IOException failure = assertThrows(IOException.class, () -> transaction().execute());
            assertTrue(failure.getMessage().contains("is still in use"), failure::getMessage);
            assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
            assertFalse(Files.exists(backup));
            assertFalse(Files.exists(tx.resolve("data-backup")));
        }
    }

    @Test void waitsForOldServerToExitAndRestartsOnItsPort() throws Exception {
        String address = "127.0.0.1";
        try (var reservation = new java.net.ServerSocket(0, 0, java.net.InetAddress.getByName(address))) {
            p.setProperty("serverPort", Integer.toString(reservation.getLocalPort()));
        }
        p.setProperty("serverAddress", address);
        save();
        Process old = fixture("server");
        Process[] child = new Process[1];
        try {
            long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
            while (!Files.exists(tx.resolve("server-listening")) && old.isAlive() && System.nanoTime() < deadline) Thread.sleep(20);
            assertTrue(Files.exists(tx.resolve("server-listening")));
            p.setProperty("oldPid", Long.toString(old.pid()));
            p.setProperty("oldStart", old.info().startInstant().orElseThrow().toString());
            save();
            Files.createFile(tx.resolve("clean-shutdown"));
            var release = java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    while (!Files.exists(tx.resolve("helper-started"))) Thread.sleep(20);
                    Thread.sleep(300);
                    Files.createFile(tx.resolve("exit-server"));
                } catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
            });
            new InstallationTransaction(tx, home, 10000, (command, directory) -> {
                assertFalse(old.isAlive(), "Old server must exit before the new app starts");
                assertTrue(command.contains("--server.port=" + p.getProperty("serverPort")));
                assertTrue(command.contains("--server.address=" + address));
                try (var socket = new java.net.ServerSocket()) {
                    socket.bind(new java.net.InetSocketAddress(address, Integer.parseInt(p.getProperty("serverPort"))));
                }
                return child[0] = fixture("healthy");
            }).execute();
            release.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("COMPLETED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
        } finally {
            old.destroyForcibly(); old.waitFor();
            if (child[0] != null) { child[0].destroyForcibly(); child[0].waitFor(); }
        }
    }

    @Test void noCleanShutdownNeverReplacesImage() throws Exception {
        assertThrows(IOException.class, () -> transaction().execute());
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version")); assertFalse(Files.exists(backup));
    }
    @Test void hungOrStalePidNeverKillsProcessOrReplacesImage() throws Exception {
        p.setProperty("oldPid", Long.toString(ProcessHandle.current().pid()));
        p.setProperty("oldStart", ProcessHandle.current().info().startInstant().orElseThrow().toString()); save();
        assertThrows(IOException.class, () -> transaction().execute());
        assertTrue(ProcessHandle.current().isAlive()); assertFalse(Files.exists(backup));
        p.setProperty("oldStart", "2000-01-01T00:00:00Z"); save();
        assertThrows(IOException.class, () -> transaction().execute());
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
    }
    @Test void exitedLinuxZombieDoesNotBlockInstallation() throws Exception {
        Assumptions.assumeTrue(os.equals("linux"));
        // Keep the parent alive without waitpid, reproducing a launcher that is not reaped.
        Process parent = new ProcessBuilder("python3", "-u", "-c",
                "import os,time,signal; pid=os.fork(); "
                + "os._exit(0) if pid == 0 else None; "
                + "signal.signal(signal.SIGTERM, lambda *_: (os.waitpid(pid, 0), os._exit(0))); "
                + "print(pid, flush=True); time.sleep(30); os.waitpid(pid, 0)")
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try {
            long pid = Long.parseLong(parent.inputReader().readLine());
            Path stat = Path.of("/proc", Long.toString(pid), "stat");
            long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
            while (!Files.readString(stat).contains(") Z") && System.nanoTime() < deadline) Thread.sleep(10);
            assertTrue(Files.readString(stat).contains(") Z"));
            ProcessHandle zombie = ProcessHandle.of(pid).orElseThrow();
            assertTrue(zombie.isAlive());
            p.setProperty("oldPid", Long.toString(pid));
            p.setProperty("oldStart", zombie.info().startInstant().orElseThrow().toString());
            save();
            Files.createFile(tx.resolve("clean-shutdown"));
            Process[] child = new Process[1];
            try {
                new InstallationTransaction(tx, home, 10000, (command, directory) -> child[0] = fixture("healthy")).execute();
                assertEquals("COMPLETED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
            } finally {
                if (child[0] != null) { child[0].destroyForcibly(); child[0].waitFor(); }
            }
        } finally { parent.destroy(); parent.waitFor(); }
    }
    @Test void recoverInterruptedBetweenRenamesWithoutDeletingImages() throws Exception {
        ImageFiles.move(install, backup); p.setProperty("state", "BACKUP_PENDING"); save();
        transaction().recover();
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
        assertTrue(Files.exists(stage)); assertFalse(Files.exists(backup));
        assertEquals("RECOVERED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
        transaction().recover();
    }
    @Test void postLaunchRecoveryRestoresBinariesAndBlocksUnsafeDataRestart() throws Exception {
        ImageFiles.move(install, backup); ImageFiles.move(stage, install);
        p.setProperty("state", "AWAITING_HEALTH"); save();
        transaction().recover();
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
        assertTrue(Files.exists(install.resolve(".updater-data-review")));
        assertEquals("keep", Files.readString(home.resolve(".fm-ai-assistent/settings.txt")));
        assertTrue(Files.exists(install.resolveSibling(install.getFileName() + ".failed-" + id)));
    }
    @Test void cannotInstallArbitraryPathsOrMutateHome() throws Exception {
        assertThrows(IOException.class, () -> ImageFiles.safeInstall(home, home));
        assertThrows(IOException.class, () -> ImageFiles.safeInstall(home.resolve(".fm-ai-assistent"), home));
        assertThrows(IOException.class, () -> ImageFiles.safeInstall(home.getRoot(), home));
        Path checkout = Files.createDirectory(temp.resolve("checkout")); Files.createDirectory(checkout.resolve(".git"));
        assertThrows(IOException.class, () -> ImageFiles.safeInstall(checkout, home));
        p.setProperty("staged", temp.resolve("unrelated").toString()); save();
        assertThrows(IOException.class, this::transaction);
    }
    @Test void backupAfterShutdownAndFailedLaunchLeaveDataSafe() throws Exception {
        Files.createFile(tx.resolve("clean-shutdown"));
        assertThrows(Exception.class, () -> transaction().execute()); // fixture launcher cannot launch
        assertEquals("keep", Files.readString(tx.resolve("data-backup/settings.txt")));
        assertEquals("keep", Files.readString(home.resolve(".fm-ai-assistent/settings.txt")));
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
        assertTrue(Files.exists(install.resolve(".updater-data-review")));
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"postgresql-14", "postgresql-19"})
    void aRunningPostgresClusterPreventsBackupAndInstallation(String clusterDirectory) throws Exception {
        Files.createFile(tx.resolve("clean-shutdown"));
        Path cluster = Files.createDirectories(home.resolve(".fm-ai-assistent").resolve(clusterDirectory));
        Files.writeString(cluster.resolve("postmaster.pid"), "12345\n");
        var failure = assertThrows(IOException.class, () -> transaction().execute());
        assertTrue(failure.getMessage().contains("PostgreSQL has not stopped"));
        assertFalse(Files.exists(tx.resolve("data-backup")));
        assertEquals("2.1.0", ImageFiles.metadata(install).getProperty("version"));
    }
    @Test void realChildAcknowledgesHealthAndCommits() throws Exception {
        Files.createFile(tx.resolve("clean-shutdown"));
        var child = new java.util.concurrent.atomic.AtomicReference<Process>();
        try {
            var transaction = new InstallationTransaction(tx, home, 10000, (command, directory) -> {
                assertEquals(ImageFiles.launcher(install, os).toString(), command.getFirst());
                Process process = fixture("healthy"); child.set(process); return process;
            });
            transaction.execute();
            assertEquals("COMPLETED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
            assertEquals("2.1.1", ImageFiles.metadata(install).getProperty("version"));
            assertEquals("2.1.0", ImageFiles.metadata(backup).getProperty("version"));
            assertEquals("keep", Files.readString(tx.resolve("data-backup/settings.txt")));
        } finally { if (child.get() != null) { child.get().destroyForcibly(); child.get().waitFor(); } }
    }
    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
    void restartClearsInheritedJpackageMarker() throws Exception {
        Files.createFile(tx.resolve("clean-shutdown"));
        String ack = tx.resolve("healthy.properties").toString().replace("'", "'\"'\"'");
        Path launcher = ImageFiles.launcher(stage, os);
        Files.writeString(launcher, "#!/bin/sh\n"
                + "[ \"${_JPACKAGE_LAUNCHER+x}\" != x ] || exit 23\n"
                + "[ \"$FM_UPDATER_TEST_SENTINEL\" = preserved ] || exit 24\n"
                + "printf 'id=" + id + "\\nversion=2.1.1\\n' > '" + ack + "'\n");
        Files.setPosixFilePermissions(launcher, java.nio.file.attribute.PosixFilePermissions.fromString("rwxr-xr-x"));
        Process child = fixture("install");
        try {
            assertTrue(child.waitFor(15, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0, child.exitValue(), () -> {
                try { return Files.readString(tx.resolve("fixture.log")); }
                catch (IOException e) { return e.toString(); }
            });
            assertEquals("COMPLETED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
        } finally { child.destroyForcibly(); child.waitFor(); }
    }
    @Test void realChildFailureRequiresRecoveryAndDoesNotRelaunchOldCode() throws Exception {
        Files.createFile(tx.resolve("clean-shutdown"));
        var transaction = new InstallationTransaction(tx, home, 10000, (command, directory) -> fixture("fail"));
        assertThrows(IOException.class, transaction::execute);
        assertEquals("DATA_REVIEW_REQUIRED", ImageFiles.properties(tx.resolve("transaction.properties")).getProperty("state"));
        transaction().recover();
        assertTrue(Files.exists(install.resolve(".updater-data-review")));
    }
    private Process fixture(String mode) throws IOException {
        var builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", os.equals("windows") ? "java.exe" : "java").toString(),
                "-cp", System.getProperty("java.class.path"), UpdaterProcessFixture.class.getName(), tx.toString(), mode).redirectErrorStream(true)
                .redirectOutput(tx.resolve("fixture.log").toFile());
        if (mode.equals("install")) {
            builder.environment().put("_JPACKAGE_LAUNCHER", "123456");
            builder.environment().put("FM_UPDATER_TEST_SENTINEL", "preserved");
        }
        return builder.start();
    }
}
