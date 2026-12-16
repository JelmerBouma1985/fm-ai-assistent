package com.github.fmaiassistent.shortlist;

import com.github.fmaiassistent.domain.entity.PlayerEntity;
import com.github.fmaiassistent.service.PlayerDatabaseService;
import com.github.fmaiassistent.steam.SteamLibraries;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;

@Service
public class ShortlistFileService {
    public static final int MAX_UPLOAD_BYTES = 20 * 1024 * 1024;
    private static final String OUTPUT_DIRECTORY_PROPERTY = "fmaiassistent.shortlists.directory";

    private final FmfShortlistFile fmf;
    private final PlayerDatabaseService players;
    private final Path outputDirectory;
    private final Deque<CreatedShortlist> recent = new ConcurrentLinkedDeque<>();
    private static final int MAX_RECENT = 10;

    @Autowired
    public ShortlistFileService(FmfShortlistFile fmf, PlayerDatabaseService players) {
        this(fmf, players, resolveOutputDirectory());
    }

    ShortlistFileService(FmfShortlistFile fmf, PlayerDatabaseService players, Path outputDirectory) {
        this.fmf = fmf;
        this.players = players;
        this.outputDirectory = outputDirectory.toAbsolutePath().normalize();
    }

    public CreatedShortlist create(String shortlistName, List<Long> playerUniqueIds) {
        if (playerUniqueIds == null || playerUniqueIds.isEmpty()) {
            throw new IllegalArgumentException("At least one player unique ID is required");
        }
        List<Long> uniqueIds = playerUniqueIds.stream().distinct().toList();
        if (uniqueIds.size() > FmfShortlistFile.MAX_EXPORT_PLAYERS) {
            throw new IllegalArgumentException("A shortlist may contain at most "
                    + FmfShortlistFile.MAX_EXPORT_PLAYERS + " players");
        }
        Map<Long, PlayerEntity> byUniqueId = new LinkedHashMap<>();
        for (PlayerEntity player : players.findAllPlayerEntities()) {
            if (player.getUniqueId() != null && player.getUniqueId() > 0) {
                byUniqueId.putIfAbsent(player.getUniqueId(), player);
            }
        }
        if (byUniqueId.isEmpty()) {
            throw new IllegalStateException(
                    "Player Unique IDs are unavailable. Select Load data again before creating a shortlist.");
        }
        List<PlayerEntity> selected = new ArrayList<>();
        List<Long> missing = new ArrayList<>();
        for (Long uniqueId : uniqueIds) {
            PlayerEntity player = byUniqueId.get(uniqueId);
            if (player == null) {
                missing.add(uniqueId);
            } else {
                selected.add(player);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Unknown FM27 player unique IDs in the loaded save: " + missing);
        }

        return createFromPlayers(shortlistName, selected);
    }

    public CreatedShortlist createFromPlayers(String shortlistName, List<PlayerEntity> selected) {
        Map<Long, String> playerNames = new LinkedHashMap<>();
        for (PlayerEntity player : selected) {
            playerNames.putIfAbsent(player.getUniqueId(), player.getName());
        }
        List<Long> uniqueIds = new ArrayList<>(playerNames.keySet());
        byte[] bytes = fmf.write(shortlistName, uniqueIds);
        try {
            Files.createDirectories(outputDirectory);
            Path path = writeFile(outputDirectory, fileStem(shortlistName), bytes);
            CreatedShortlist created = new CreatedShortlist(
                    shortlistName.strip(),
                    path.toAbsolutePath().normalize(),
                    bytes.length,
                    playerNames.values().stream().toList(),
                    List.copyOf(uniqueIds),
                    OffsetDateTime.now().toString());
            recent.addFirst(created);
            while (recent.size() > MAX_RECENT) {
                recent.removeLast();
            }
            return created;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write the FM27 shortlist to " + outputDirectory, exception);
        }
    }

    public FmfShortlistFile.Shortlist read(java.io.InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(MAX_UPLOAD_BYTES + 1);
        if (bytes.length > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Shortlist upload is larger than 20 MB");
        }
        return fmf.read(bytes);
    }

    /** Session-only history of created shortlists, newest first. Files live on disk; this list does not persist. */
    public List<CreatedShortlist> recent() {
        return List.copyOf(recent);
    }

    private static Path writeFile(Path directory, String stem, byte[] bytes) throws IOException {
        Path candidate = directory.resolve(stem + ".fmf");
        for (int suffix = 2; ; suffix++) {
            try {
                return Files.write(candidate, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } catch (FileAlreadyExistsException exception) {
                candidate = directory.resolve(stem + "-" + suffix + ".fmf");
            }
        }
    }

    private static String fileStem(String shortlistName) {
        if (shortlistName == null || shortlistName.isBlank()) {
            throw new IllegalArgumentException("shortlistName is required");
        }
        String stem = shortlistName.strip()
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                .replaceAll("\\s+", " ");
        if (stem.equals(".") || stem.equals("..") || stem.isBlank()) {
            return "fm-ai-shortlist";
        }
        return stem.length() > 120 ? stem.substring(0, 120).strip() : stem;
    }

    private static Path resolveOutputDirectory() {
        return resolveOutputDirectory(Path.of(System.getProperty("user.home")));
    }

    static Path resolveOutputDirectory(Path home) {
        String configured = System.getProperty(OUTPUT_DIRECTORY_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        Path nativeDefault = home.resolve("Documents/Sports Interactive/Football Manager 27/shortlists")
                .toAbsolutePath().normalize();
        if (Files.isDirectory(nativeDefault)) {
            return nativeDefault;
        }
        // The library holding FM27 wins over stale shortlists folders in other libraries.
        java.util.Optional<Path> gameLib = SteamLibraries.libraryWithApp(home, SteamLibraries.FM27_APP_ID);
        if (gameLib.isPresent()) {
            return gameLib.get()
                    .resolve("steamapps/compatdata/" + SteamLibraries.FM27_APP_ID
                            + "/pfx/drive_c/users/steamuser/Documents/Sports Interactive/Football Manager 27/shortlists")
                    .toAbsolutePath().normalize();
        }
        List<Path> candidates = new ArrayList<>();
        for (Path userDir : SteamLibraries.fmProtonUserDirectories(home)) {
            candidates.add(userDir.resolve("Documents/Sports Interactive/Football Manager 27/shortlists"));
            candidates.add(userDir.resolve("AppData/Local/Sports Interactive/Football Manager 27/cloud/shortlists"));
        }
        return candidates.stream()
                .map(path -> path.toAbsolutePath().normalize())
                .distinct()
                .filter(Files::isDirectory)
                .findFirst()
                .orElse(nativeDefault);
    }

    public record CreatedShortlist(
            String name,
            Path path,
            int fileSize,
            List<String> players,
            List<Long> playerUniqueIds,
            String createdAt) {
        public Map<String, Object> toMap() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("name", name);
            result.put("file_path", path.toString());
            result.put("file_size", fileSize);
            result.put("player_count", players.size());
            result.put("players", players);
            result.put("player_unique_ids", playerUniqueIds);
            result.put("next_step", "In FM27, open Scouting > Shortlists and import this .fmf file.");
            return result;
        }
    }
}
