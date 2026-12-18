package com.github.fmaiassistent.mcp;

import com.github.fmaiassistent.service.ClubDatabaseService;
import com.github.fmaiassistent.domain.entity.ClubEntity;
import com.github.fmaiassistent.managedclub.ManagedClubContext;
import com.github.fmaiassistent.managedclub.ManagedClubContextService;
import com.github.fmaiassistent.service.PlayerDatabaseService;
import com.github.fmaiassistent.domain.entity.PlayerEntity;
import com.github.fmaiassistent.domain.entity.RecruitmentCaseEntity;
import com.github.fmaiassistent.domain.entity.StaffEntity;
import com.github.fmaiassistent.repository.StaffFilterCriteria;
import com.github.fmaiassistent.service.StaffDatabaseService;
import com.github.fmaiassistent.staff.StaffAttributeDefinitions;
import com.github.fmaiassistent.staff.StaffRoleRatingCalculator;
import com.github.fmaiassistent.player.AttributeDefinitions;
import com.github.fmaiassistent.player.FieldDef;
import com.github.fmaiassistent.shortlist.FmfShortlistFile;
import com.github.fmaiassistent.shortlist.ShortlistFileService;
import com.github.fmaiassistent.recruitment.RecruitmentCaseService;
import com.github.fmaiassistent.snapshot.SnapshotStatusService;
import com.github.fmaiassistent.player.PositionTextFormatter;
import com.github.fmaiassistent.player.PlayerMapper;
import org.springframework.ai.tool.annotation.Tool;
import com.github.fmaiassistent.tools.ToolInfo;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

@Service
public class FmAiAssistentTools {
    private static final int DEFAULT_LIMIT = 50;
    private static final int DEFAULT_SEARCH_LIMIT = 20;
    private static final int MAX_LIMIT = 250;
    private static final int DEFAULT_SHORTLIST_LIMIT = 8;
    private static final int MAX_SHORTLIST_LIMIT = 30;
    private static final int DEFAULT_REPUTATION_MARGIN = 750;
    private static final int DEFAULT_MIN_POSITION_SCORE = 15;
    private static final int SOURCE_CLUB_REPUTATION_MARGIN = 1000;

    private final PlayerDatabaseService players;
    private final ClubDatabaseService clubs;
    private final ManagedClubContextService managedClubs;
    private final StaffDatabaseService staff;
    private final PlayerMapper playerMapper;
    private final JdbcTemplate jdbc;
    private final ShortlistFileService shortlistFiles;
    private final RecruitmentCaseService recruitmentCases;
    private final SnapshotStatusService snapshots;

    public FmAiAssistentTools(
            PlayerDatabaseService players,
            ClubDatabaseService clubs,
            ManagedClubContextService managedClubs,
            StaffDatabaseService staff,
            PlayerMapper playerMapper,
            JdbcTemplate jdbc,
            ShortlistFileService shortlistFiles,
            RecruitmentCaseService recruitmentCases,
            SnapshotStatusService snapshots) {
        this.players = players;
        this.clubs = clubs;
        this.managedClubs = managedClubs;
        this.staff = staff;
        this.playerMapper = playerMapper;
        this.jdbc = jdbc;
        this.shortlistFiles = shortlistFiles;
        this.recruitmentCases = recruitmentCases;
        this.snapshots = snapshots;
    }

    @ToolInfo(category = ToolInfo.Category.CLUBS)
    @Tool(name = "fm27_find_clubs", description = "Find FM27 clubs by name, nation, competition, reputation, facilities and finances. Facility ratings use FM's 0-20 scale. Money values are raw pounds.")
    @Transactional(readOnly = true)
    public Map<String, Object> findClubs(
            @ToolParam(required = false, description = "Club name contains filter, for example Feyenoord") String name,
            @ToolParam(required = false, description = "Nation exact filter, for example Netherlands") String nation,
            @ToolParam(required = false, description = "Competition exact filter, for example Eredivisie") String competition,
            @ToolParam(required = false, description = "Minimum club reputation") Integer reputationMin,
            @ToolParam(required = false, description = "Minimum training-facilities rating, 0-20") Integer trainingFacilitiesMin,
            @ToolParam(required = false, description = "Minimum youth-facilities rating, 0-20") Integer youthFacilitiesMin,
            @ToolParam(required = false, description = "Minimum youth-coaching rating, 0-20") Integer youthCoachingMin,
            @ToolParam(required = false, description = "Minimum youth-recruitment rating, 0-20") Integer youthRecruitmentMin,
            @ToolParam(required = false, description = "Maximum number of clubs to return") Integer limit,
            @ToolParam(required = false, description = "Number of matching clubs to skip. Defaults to 0.") Integer offset) {
        int safeLimit = safeLimit(limit == null ? DEFAULT_SEARCH_LIMIT : limit);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        List<ClubEntity> matches = allClubs().stream()
                .filter(club -> contains(club.getName(), name))
                .filter(club -> blank(nation) || equalsIgnoreCase(club.getNation(), nation))
                .filter(club -> blank(competition) || equalsIgnoreCase(club.getCompetition(), competition))
                .filter(club -> reputationMin == null || value(club.getReputation()) >= reputationMin)
                .filter(club -> trainingFacilitiesMin == null || value(club.getTrainingFacilities()) >= trainingFacilitiesMin)
                .filter(club -> youthFacilitiesMin == null || value(club.getYouthFacilities()) >= youthFacilitiesMin)
                .filter(club -> youthCoachingMin == null || value(club.getYouthCoaching()) >= youthCoachingMin)
                .filter(club -> youthRecruitmentMin == null || value(club.getYouthRecruitment()) >= youthRecruitmentMin)
                .sorted(Comparator
                        .comparing((ClubEntity club) -> value(club.getReputation())).reversed()
                        .thenComparing(ClubEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();
        List<Map<String, Object>> rows = matches.stream()
                .skip(safeOffset)
                .limit(safeLimit)
                .map(this::clubMap)
                .toList();
        Map<String, Object> out = result("clubs", rows, safeLimit);
        out.put("total_matches", matches.size());
        out.put("offset", safeOffset);
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.CLUBS)
    @Tool(name = "fm27_get_club_context", description = "Get a club profile, facility ratings, finances and squad snapshot including player fitness for transfer and availability advice. Facility ratings use FM's 0-20 scale. Money values are raw pounds. Null fitness values are not available in the loaded snapshot.")
    @Transactional(readOnly = true)
    public Map<String, Object> getClubContext(
            @ToolParam(description = "Club name, for example Feyenoord") String clubName,
            @ToolParam(required = false, description = "Maximum squad players to return") Integer squadLimit) {
        ClubEntity club = requireClub(clubName);
        List<PlayerEntity> squad = squadPlayers(club).stream()
                .sorted(Comparator
                        .comparing((PlayerEntity player) -> value(player.getCa())).reversed()
                        .thenComparing(PlayerEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("club", clubMap(club));
        out.put("squad_summary", squadSummary(squad));
        out.put("squad", squad.stream()
                .limit(safeLimit(squadLimit))
                .map(this::playerSummaryMap)
                .toList());
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.SCOUTING)
    @Tool(name = "fm27_find_players", description = "Search FM27 players using the same data available in the UI. Money values are raw pounds.")
    @Transactional(readOnly = true)
    public Map<String, Object> findPlayers(
            @ToolParam(required = false, description = "Player name contains filter") String name,
            @ToolParam(required = false, description = "Gender exact filter: male or female") String gender,
            @ToolParam(required = false, description = "Nationality exact filter") String nationality,
            @ToolParam(required = false, description = "Playing nation exact filter") String playingNation,
            @ToolParam(required = false, description = "Playing competition exact filter") String playingCompetition,
            @ToolParam(required = false, description = "Club or playing club exact filter") String club,
            @ToolParam(required = false, description = "Minimum age") Integer ageMin,
            @ToolParam(required = false, description = "Maximum age") Integer ageMax,
            @ToolParam(required = false, description = "Minimum current ability") Integer caMin,
            @ToolParam(required = false, description = "Maximum current ability") Integer caMax,
            @ToolParam(required = false, description = "Minimum potential ability") Integer paMin,
            @ToolParam(required = false, description = "Maximum potential ability") Integer paMax,
            @ToolParam(required = false, description = "Maximum asking price in pounds") Long askingPriceMax,
            @ToolParam(required = false, description = "Maximum weekly salary in pounds") Integer salaryWeeklyMax,
            @ToolParam(required = false, description = "Minimum world reputation") Integer worldReputationMin,
            @ToolParam(required = false, description = "Maximum world reputation") Integer worldReputationMax,
            @ToolParam(required = false, description = "Transfer-listed filter. Use true for only transfer-listed players, false for only players not transfer-listed.") Boolean transferListed,
            @ToolParam(required = false, description = "Listed-for-loan filter. Use true for only loan-listed players, false for only players not listed for loan.") Boolean listedForLoan,
            @ToolParam(required = false, description = "Transfer-agreed filter. Use true for players who already agreed a future move, false to exclude them.") Boolean transferAgreed,
            @ToolParam(required = false, description = "Future transfer destination club exact filter.") String futureTransferClub,
            @ToolParam(required = false, description = "Injury filter. Use true for only injured players, false for only currently fit players.") Boolean injured,
            @ToolParam(required = false, description = "International-duty filter. Use true for only players away on duty, false for only available players.") Boolean onDuty,
            @ToolParam(required = false, description = "Position code such as GK, DL, DC, DR, DMC, MC, AML, AMR or ST.") String position,
            @ToolParam(required = false, description = "Minimum position ability, 1-20. Defaults to 15 when position is supplied.") Integer minimumPositionScore,
            @ToolParam(required = false, description = "Preferred stronger foot: left, right or either.") String preferredFoot,
            @ToolParam(required = false, description = "Minimum player attributes keyed by MCP column name, for example {PASSING:14, DECISIONS:13}.") Map<String, Integer> minimumAttributes,
            @ToolParam(required = false, description = "Sort by pa, ca, asking_price, salary, age or name. Defaults to pa.") String sortBy,
            @ToolParam(required = false, description = "Sort direction: asc or desc. Defaults to desc.") String sortDirection,
            @ToolParam(required = false, description = "Number of matching players to skip. Defaults to 0.") Integer offset,
            @ToolParam(required = false, description = "compact or full. Defaults to compact; use full only when attributes are needed.") String detailLevel,
            @ToolParam(required = false, description = "Maximum players to return") Integer limit) {
        int safeLimit = safeLimit(limit == null ? DEFAULT_SEARCH_LIMIT : limit);
        PositionSpec positionSpec = resolvePosition(position);
        int safePositionMinimum = positionSpec == null ? 1
                : Math.max(1, Math.min(20, minimumPositionScore == null ? DEFAULT_MIN_POSITION_SCORE : minimumPositionScore));
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        validatePlayerSearchOptions(preferredFoot, minimumAttributes, sortDirection, detailLevel);
        Predicate<PlayerEntity> filter = player ->
                contains(player.getName(), name)
                        && (blank(gender) || equalsIgnoreCase(player.getGender(), gender))
                        && (blank(nationality) || equalsIgnoreCase(player.getNationality(), nationality))
                        && (blank(playingNation) || equalsIgnoreCase(playingNation(player), playingNation))
                        && (blank(playingCompetition) || equalsIgnoreCase(playingCompetition(player), playingCompetition))
                        && (blank(club) || equalsIgnoreCase(player.getClub(), club) || equalsIgnoreCase(player.getPlayingClub(), club))
                        && inRange(asInteger(player.getAge()), ageMin, ageMax)
                        && inRange(player.getCa(), caMin, caMax)
                        && inRange(player.getPa(), paMin, paMax)
                        && (askingPriceMax == null || value(player.getAskingPrice()) <= askingPriceMax)
                        && (salaryWeeklyMax == null || value(player.getSalaryWeeklyRaw()) <= salaryWeeklyMax)
                        && inRange(player.getWorldReputation(), worldReputationMin, worldReputationMax)
                        && matchesBoolean(player.getTransferListed(), transferListed)
                        && matchesBoolean(player.getListedForLoan(), listedForLoan)
                        && matchesBoolean(player.getTransferAgreed(), transferAgreed)
                        && (blank(futureTransferClub) || equalsIgnoreCase(player.getFutureTransferClub(), futureTransferClub))
                        && matchesBoolean(player.getInjured(), injured)
                        && matchesBoolean(player.getOnDuty(), onDuty)
                        && (positionSpec == null || positionScore(player, positionSpec) >= safePositionMinimum)
                        && matchesPreferredFoot(player, preferredFoot)
                        && matchesMinimumAttributes(player, minimumAttributes);
        List<PlayerEntity> matches = allPlayers().stream().filter(filter).toList();
        boolean full = "full".equalsIgnoreCase(detailLevel);
        List<Map<String, Object>> rows = matches.stream()
                .sorted(playerComparator(sortBy, sortDirection))
                .skip(safeOffset)
                .limit(safeLimit)
                .map(full ? this::playerFullMap : this::playerSummaryMap)
                .toList();
        Map<String, Object> out = result("players", rows, safeLimit);
        out.put("total_matches", matches.size());
        out.put("offset", safeOffset);
        out.put("detail_level", full ? "full" : "compact");
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.SCOUTING)
    @Tool(name = "fm27_get_player_details", description = "Get full player details including fitness (match load, training load, injury susceptibility, condition, sharpness, overall risk and fatigue), player traits, attributes, positions, CA/PA, reputation, contract and club data. Fitness units accompany raw values; null means unavailable in this snapshot. Player traits describe playing tendencies to consider when advising on roles and tactics; an empty string means no traits.")
    @Transactional(readOnly = true)
    public Map<String, Object> getPlayerDetails(
            @ToolParam(required = false, description = "Player name. Exact match is preferred; contains match is used as fallback.") String name,
            @ToolParam(required = false, description = "Preferred authoritative FM27 UNIQUE_ID/player_unique_id.") Long playerUniqueId,
            @ToolParam(required = false, description = "Maximum matching players to return") Integer limit) {
        int safeLimit = safeLimit(limit);
        if (playerUniqueId != null) {
            List<Map<String, Object>> rows = allPlayers().stream()
                    .filter(player -> Objects.equals(player.getUniqueId(), playerUniqueId))
                    .limit(safeLimit)
                    .map(this::playerFullMap)
                    .toList();
            return withSnapshot(result("players", rows, safeLimit));
        }
        if (blank(name)) {
            throw new IllegalArgumentException("name or playerUniqueId is required");
        }
        String normalized = normalize(name);
        List<Map<String, Object>> exact = allPlayers().stream()
                .filter(player -> normalize(player.getName()).equals(normalized))
                .sorted(Comparator.comparing(PlayerEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .limit(safeLimit)
                .map(this::playerFullMap)
                .toList();
        List<Map<String, Object>> rows = exact.isEmpty()
                ? allPlayers().stream()
                        .filter(player -> contains(player.getName(), name))
                        .sorted(Comparator.comparing(PlayerEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                        .limit(safeLimit)
                        .map(this::playerFullMap)
                        .toList()
                : exact;
        return withSnapshot(result("players", rows, safeLimit));
    }

    @ToolInfo(category = ToolInfo.Category.STAFF)
    @Tool(name = "fm27_find_staff", description = "Search FM27 staff by identity, job, club, ability, reputation, contract, salary, attributes and calculated coaching-role stars. Staff attributes use FM's 0-20 scale; money values are raw pounds.")
    @Transactional(readOnly = true)
    public Map<String, Object> findStaff(
            @ToolParam(required = false, description = "Staff name contains filter") String name,
            @ToolParam(required = false, description = "Gender exact filter: male or female") String gender,
            @ToolParam(required = false, description = "Nationality exact filter") String nationality,
            @ToolParam(required = false, description = "Current club exact filter") String club,
            @ToolParam(required = false, description = "Division exact filter") String division,
            @ToolParam(required = false, description = "Job exact filter, for example Coach, Scout or Head of Youth Development") String job,
            @ToolParam(required = false, description = "Minimum age") Integer ageMin,
            @ToolParam(required = false, description = "Maximum age") Integer ageMax,
            @ToolParam(required = false, description = "Minimum current ability") Integer caMin,
            @ToolParam(required = false, description = "Maximum current ability") Integer caMax,
            @ToolParam(required = false, description = "Minimum potential ability") Integer paMin,
            @ToolParam(required = false, description = "Maximum potential ability") Integer paMax,
            @ToolParam(required = false, description = "Minimum current reputation") Integer currentReputationMin,
            @ToolParam(required = false, description = "Minimum world reputation") Integer worldReputationMin,
            @ToolParam(required = false, description = "Maximum current weekly salary in pounds") Long salaryWeeklyMax,
            @ToolParam(required = false, description = "Earliest contract end date, ISO-8601 yyyy-MM-dd") String contractEndFrom,
            @ToolParam(required = false, description = "Latest contract end date, ISO-8601 yyyy-MM-dd") String contractEndTo,
            @ToolParam(required = false, description = "Minimum staff attributes keyed by English snake_case name, for example {judging_player_ability:16, judging_player_potential:17}") Map<String, Integer> minimumAttributes,
            @ToolParam(required = false, description = "FM27 coaching assignment key, for example attacking_technical, defending_tactical, possession_technical, goalkeeping, fitness or set_pieces") String coachingRole,
            @ToolParam(required = false, description = "Minimum calculated coaching rating from 0.5 to 5 stars. Uses the selected coachingRole, or the staff member's best role when coachingRole is omitted") Double minimumCoachingStars,
            @ToolParam(required = false, description = "Sort by ca, pa, age, salary, world_reputation, name, an English staff attribute or a coaching assignment key. Defaults to ca") String sortBy,
            @ToolParam(required = false, description = "Sort direction: asc or desc. Defaults to desc") String sortDirection,
            @ToolParam(required = false, description = "Number of matching staff to skip. Defaults to 0") Integer offset,
            @ToolParam(required = false, description = "Maximum staff members to return") Integer limit) {
        validateStaffAttributes(minimumAttributes);
        String normalizedRole = StaffRoleRatingCalculator.normalizeRoleKey(coachingRole);
        if (!normalizedRole.isBlank() && !StaffRoleRatingCalculator.BY_KEY.containsKey(normalizedRole)) {
            throw new IllegalArgumentException("unsupported coachingRole: " + coachingRole);
        }
        if (minimumCoachingStars != null && (minimumCoachingStars < 0.5 || minimumCoachingStars > 5.0)) {
            throw new IllegalArgumentException("minimumCoachingStars must be between 0.5 and 5");
        }
        if (!blank(sortDirection) && !"asc".equalsIgnoreCase(sortDirection) && !"desc".equalsIgnoreCase(sortDirection)) {
            throw new IllegalArgumentException("sortDirection must be asc or desc");
        }
        int safeLimit = safeLimit(limit == null ? DEFAULT_SEARCH_LIMIT : limit);
        int safeOffset = Math.max(0, offset == null ? 0 : offset);
        LocalDate contractFrom = parseDate(contractEndFrom, "contractEndFrom");
        LocalDate contractTo = parseDate(contractEndTo, "contractEndTo");
        if (contractFrom != null && contractTo != null && contractFrom.isAfter(contractTo)) {
            throw new IllegalArgumentException("contractEndFrom must be on or before contractEndTo");
        }
        Map<String, Integer> normalizedAttributes = normalizedStaffAttributes(minimumAttributes);
        StaffFilterCriteria filter = new StaffFilterCriteria(
                name, gender, nationality, club, division, job, ageMin, ageMax, caMin, caMax, paMin, paMax,
                currentReputationMin, worldReputationMin, salaryWeeklyMax,
                contractFrom, contractTo, normalizedAttributes, normalizedRole, minimumCoachingStars, Map.of());
        List<StaffEntity> matches = staff.findStaff(filter);
        List<Map<String, Object>> rows = matches.stream().sorted(staffComparator(sortBy, sortDirection))
                .skip(safeOffset).limit(safeLimit)
                .map(value -> staffSearchMap(value, normalizedAttributes, normalizedRole)).toList();
        Map<String, Object> out = result("staff", rows, safeLimit);
        out.put("total_matches", matches.size());
        out.put("offset", safeOffset);
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.STAFF)
    @Tool(name = "fm27_get_staff_details", description = "Get a full FM27 staff profile including authoritative Unique ID, job, CA/PA, reputation, contract, English attributes and all nine calculated coaching-role ratings with their weighted attributes.")
    @Transactional(readOnly = true)
    public Map<String, Object> getStaffDetails(
            @ToolParam(required = false, description = "Staff name. Exact match is preferred; contains match is used as fallback") String name,
            @ToolParam(required = false, description = "Preferred authoritative FM27 staff_unique_id") Long staffUniqueId,
            @ToolParam(required = false, description = "Maximum matching staff members to return") Integer limit) {
        int safeLimit = safeLimit(limit);
        if (staffUniqueId != null) {
            List<Map<String, Object>> rows = staff.findByUniqueId(staffUniqueId).stream().map(StaffEntity::toApiMap).toList();
            return withSnapshot(result("staff", rows, safeLimit));
        }
        if (blank(name)) {
            throw new IllegalArgumentException("name or staffUniqueId is required");
        }
        String wanted = normalize(name);
        List<StaffEntity> candidates = staff.findStaff(new StaffFilterCriteria(
                name, "", "", "", "", "", null, null, null, null, null, null,
                null, null, null, null, null, Map.of(), "", null, Map.of()));
        List<StaffEntity> exact = candidates.stream().filter(value -> normalize(value.getName()).equals(wanted)).toList();
        List<Map<String, Object>> rows = (exact.isEmpty() ? candidates : exact).stream()
                .sorted(Comparator.comparing(StaffEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .limit(safeLimit).map(StaffEntity::toApiMap).toList();
        return withSnapshot(result("staff", rows, safeLimit));
    }

    @ToolInfo(category = ToolInfo.Category.STAFF, snapshot = false)
    @Tool(name = "fm27_get_staff_coaching_roles", description = "List the nine FM27 training assignments, their role-specific attribute weights, common mental attributes and the 0-20 quality scale used by staff search results.")
    public Map<String, Object> getStaffCoachingRoles() {
        List<Map<String, Object>> roles = StaffRoleRatingCalculator.ROLES.stream().map(role -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("role", role.key());
            out.put("label", role.label());
            List<Map<String, Object>> attributes = role.weights().entrySet().stream().map(weighted -> {
                Map<String, Object> attribute = new LinkedHashMap<>();
                attribute.put("key", weighted.getKey());
                attribute.put("label", StaffAttributeDefinitions.BY_KEY.get(weighted.getKey()).label());
                attribute.put("weight", weighted.getValue());
                return attribute;
            }).toList();
            out.put("attributes", attributes);
            return out;
        }).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("roles", roles);
        out.put("score_formula", "sum(attribute * weight) / 15");
        out.put("star_formula", "FM27 weighted score rounded to the nearest half star, 0.5 to 5.0");
        out.put("quality_scale", List.of(
                Map.of("quality", "Elite", "minimum", 20, "maximum", 20),
                Map.of("quality", "Outstanding", "minimum", 18, "maximum", 19),
                Map.of("quality", "Very Good", "minimum", 15, "maximum", 17),
                Map.of("quality", "Good", "minimum", 12, "maximum", 14),
                Map.of("quality", "Average", "minimum", 10, "maximum", 11),
                Map.of("quality", "Competent", "minimum", 7, "maximum", 9),
                Map.of("quality", "Reasonable", "minimum", 4, "maximum", 6),
                Map.of("quality", "Unsuited", "minimum", 1, "maximum", 3)));
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.EXPORT, effect = ToolInfo.Effect.LOCAL_FILE_EXPORT)
    @Tool(
            name = "fm27_create_shortlist_file",
            description = "Create an importable FM27 player-shortlist .fmf file after recruitment candidates have been selected. Pass the UNIQUE_ID/player_unique_id values returned by the player and recruitment tools. This creates a shortlist, not a tactic.")
    public Map<String, Object> createShortlistFile(
            @ToolParam(description = "Name shown for the shortlist in FM27 and used for the output filename") String shortlistName,
            @ToolParam(description = "Up to " + FmfShortlistFile.MAX_EXPORT_PLAYERS
                    + " FM27 player UNIQUE_ID values in the desired shortlist order") List<Long> playerUniqueIds) {
        return withSnapshot(new LinkedHashMap<>(shortlistFiles.create(shortlistName, playerUniqueIds).toMap()));
    }

    @ToolInfo(category = ToolInfo.Category.TACTICS, snapshot = false)
    @Tool(name = "fm27_get_role_attributes", description = "Get FM27 positional roles and the primary/secondary attributes that matter for each role. Use this for tactical fit and transfer advice.")
    @Transactional(readOnly = true)
    public Map<String, Object> getRoleAttributes(
            @ToolParam(required = false, description = "Phase exact filter: In Possession or Out of Possession") String phase,
            @ToolParam(required = false, description = "Position group exact filter, for example Striker, Goalkeeper, Defender Central, Midfielder Central") String positionGroup,
            @ToolParam(required = false, description = "Role name contains filter, for example Advanced Forward, Ball-Playing Centre-Back, Goalkeeper") String roleName,
            @ToolParam(required = false, description = "Maximum roles to return") Integer limit) {
        int safeLimit = safeLimit(limit);
        List<RoleAttributeRow> rows = roleAttributeRows();

        Map<RoleKey, RoleBucket> grouped = new LinkedHashMap<>();
        rows.stream()
                .filter(row -> blank(phase) || equalsIgnoreCase(row.phase(), phase))
                .filter(row -> blank(positionGroup) || equalsIgnoreCase(row.positionGroup(), positionGroup))
                .filter(row -> contains(row.roleName(), roleName))
                .forEach(row -> grouped
                        .computeIfAbsent(new RoleKey(row.game(), row.positionGroup(), row.roleName(), row.phase()), RoleBucket::new)
                        .add(row));

        List<Map<String, Object>> roles = grouped.values().stream()
                .limit(safeLimit)
                .map(RoleBucket::toMap)
                .toList();

        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("phase", phase);
        filters.put("position_group", positionGroup);
        filters.put("role_name", roleName);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", roles.size());
        out.put("limit", safeLimit);
        out.put("filters", filters);
        out.put("usage", "Compare a player's ATTRIBUTES from fm27_get_player_details with primary_attributes and secondary_attributes. Primary attributes matter most for the role.");
        out.put("roles", roles);
        return withSnapshot(out);
    }

    @ToolInfo(category = ToolInfo.Category.SCOUTING)
    @Tool(name = "fm27_transfer_shortlist", description = "Primary recruitment tool. Returns a compact ranked shortlist using squad strength, position and role fit, CA/PA, price, wage, reputation, source club, availability and time at club. Call this before broad player searches or player details.")
    @Transactional(readOnly = true)
    public Map<String, Object> transferShortlist(
            @ToolParam(description = "Managing club name, for example Feyenoord") String managingClub,
            @ToolParam(required = false, description = "Position: GK, DL, DC, DR, WBL, DMC, WBR, ML, MC, MR, AML, AMC, AMR or ST. Full names also work.") String position,
            @ToolParam(required = false, description = "Optional FM27 role name for attribute fit, for example Ball-Playing Centre-Back.") String roleName,
            @ToolParam(required = false, description = "Role phase: In Possession or Out of Possession. Omit to combine matching phases.") String phase,
            @ToolParam(required = false, description = "Minimum position ability 1-20. Defaults to 15 when position is supplied.") Integer minimumPositionScore,
            @ToolParam(required = false, description = "Maximum player age. No limit when omitted.") Integer maxAge,
            @ToolParam(required = false, description = "Minimum current ability. No minimum when omitted.") Integer minCurrentAbility,
            @ToolParam(required = false, description = "Minimum potential ability. No minimum when omitted.") Integer minPotentialAbility,
            @ToolParam(required = false, description = "Maximum asking price in pounds. If omitted, uses the club transfer budget.") Long maxAskingPrice,
            @ToolParam(required = false, description = "Maximum current weekly salary in pounds. Omit to score wage fit without excluding players.") Integer maxWeeklySalary,
            @ToolParam(required = false, description = "Extra player reputation above club reputation considered plausible. Defaults to 750.") Integer reputationMargin,
            @ToolParam(required = false, description = "Minimum time at current club. ISO-8601 period like P1Y or plain days like 365. Defaults to P1Y.") String minimumTimeAtCurrentClub,
            @ToolParam(required = false, description = "Minimum estimated willingness: high, medium or low. Defaults to low so eligible players are not silently discarded.") String minimumEstimatedWillingness,
            @ToolParam(required = false, description = "Transfer-listed filter. true=only listed, false=exclude listed.") Boolean transferListed,
            @ToolParam(required = false, description = "Loan-listed filter. true=only loan-listed, false=exclude loan-listed.") Boolean listedForLoan,
            @ToolParam(required = false, description = "Transfer-agreed filter. Defaults to false because agreed players are unavailable.") Boolean transferAgreed,
            @ToolParam(required = false, description = "Injury filter. false=fit only, true=injured only, omit=both.") Boolean injured,
            @ToolParam(required = false, description = "Maximum candidates. Defaults to 8, maximum 30.") Integer limit) {
        ClubEntity club = requireClub(managingClub);
        PositionSpec positionSpec = resolvePosition(position);
        if (!blank(roleName) && positionSpec == null) {
            throw new IllegalArgumentException("position is required when roleName is supplied");
        }
        int positionMinimum = positionSpec == null
                ? 1
                : Math.max(1, Math.min(20, minimumPositionScore == null ? DEFAULT_MIN_POSITION_SCORE : minimumPositionScore));
        RoleProfile roleProfile = resolveRoleProfile(positionSpec, roleName, phase);

        List<PlayerEntity> allPlayers = allPlayers();
        Map<String, ClubEntity> clubsByName = clubsByName(allClubs());
        List<PlayerEntity> squad = currentSquad(allPlayers, club);
        List<PlayerEntity> positionSquad = positionSpec == null
                ? squad
                : squad.stream().filter(player -> positionScore(player, positionSpec) >= positionMinimum).toList();

        long budget = Math.max(0L, value(club.getTransferBudget()));
        int safeReputationMargin = reputationMargin == null ? DEFAULT_REPUTATION_MARGIN : Math.max(0, reputationMargin);
        Period minimumTime = parsePeriod(minimumTimeAtCurrentClub, Period.ofYears(1));
        long priceCap = maxAskingPrice == null ? budget : Math.max(0L, maxAskingPrice);
        long wageCeiling = maxWeeklySalary == null
                ? inferredWeeklyWageCeiling(squad, club)
                : Math.max(0L, maxWeeklySalary);
        int benchmarkCa = firstTeamAverageCa(positionSquad);
        int shortlistLimit = limit == null ? DEFAULT_SHORTLIST_LIMIT : Math.max(1, Math.min(limit, MAX_SHORTLIST_LIMIT));
        Boolean effectiveTransferAgreed = transferAgreed == null ? Boolean.FALSE : transferAgreed;
        Willingness minimumWillingness = parseWillingness(minimumEstimatedWillingness, Willingness.LOW);
        Map<Long, RecruitmentCaseEntity> evidenceByPlayer = recruitmentCases.byPlayerUniqueId();

        List<ScoredCandidate> candidatePool = new ArrayList<>();
        int excludedByVerifiedEvidence = 0;
        int excludedByWillingness = 0;
        int excludedByPrice = 0;
        for (PlayerEntity player : allPlayers) {
            if (belongsToClub(player, club)
                    || !sameGender(player.getGender(), club.getGender())
                    || !inRange(asInteger(player.getAge()), null, maxAge)
                    || !inRange(player.getCa(), minCurrentAbility, null)
                    || !inRange(player.getPa(), minPotentialAbility, null)
                    || !matchesBoolean(player.getTransferListed(), transferListed)
                    || !matchesBoolean(player.getListedForLoan(), listedForLoan)
                    || !matchesBoolean(player.getTransferAgreed(), effectiveTransferAgreed)
                    || !matchesBoolean(player.getInjured(), injured)) {
                continue;
            }

            int candidatePositionScore = positionSpec == null ? bestPositionScore(player) : positionScore(player, positionSpec);
            if (candidatePositionScore < positionMinimum) {
                continue;
            }
            long askingPrice = value(player.getAskingPrice());
            boolean priceKnown = askingPrice > 0;
            boolean freeAgent = blank(player.getClub());
            if (priceKnown && askingPrice > priceCap) {
                excludedByPrice++;
                continue;
            }
            if (maxWeeklySalary != null && value(player.getSalaryWeeklyRaw()) > maxWeeklySalary) {
                continue;
            }

            ClubEntity sourceClub = clubsByName.get(normalize(player.getClub()));
            RecruitmentCaseEntity evidence = evidenceByPlayer.get(player.getUniqueId());
            if (RecruitmentCaseService.excludesCandidate(evidence)) {
                excludedByVerifiedEvidence++;
                continue;
            }
            Willingness willingness = RecruitmentCaseService.verifiedInterest(evidence)
                    ? Willingness.HIGH
                    : willingness(player, club, sourceClub, safeReputationMargin, minimumTime);
            if (willingness.ordinal() > minimumWillingness.ordinal()) {
                excludedByWillingness++;
                continue;
            }

            RoleFit roleFit = roleFit(player, roleProfile);
            double score = decisionScore(
                    player,
                    candidatePositionScore,
                    benchmarkCa,
                    priceKnown,
                    freeAgent,
                    priceCap,
                    wageCeiling,
                    willingness,
                    roleFit);
            candidatePool.add(new ScoredCandidate(
                    player,
                    sourceClub,
                    candidatePositionScore,
                    roleFit,
                    willingness,
                    priceKnown,
                    freeAgent,
                    evidence,
                    score));
        }

        candidatePool.sort(Comparator
                .comparingDouble(ScoredCandidate::decisionScore).reversed()
                .thenComparing(Comparator.comparingInt(
                        (ScoredCandidate candidate) -> value(candidate.player().getPa())).reversed())
                .thenComparing(Comparator.comparingInt(
                        (ScoredCandidate candidate) -> value(candidate.player().getCa())).reversed())
                .thenComparing(candidate -> candidate.player().getName(), Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

        List<Map<String, Object>> candidates = new ArrayList<>();
        for (int index = 0; index < Math.min(shortlistLimit, candidatePool.size()); index++) {
            candidates.add(recommendationMap(
                    index + 1,
                    candidatePool.get(index),
                    club,
                    benchmarkCa,
                    priceCap,
                    wageCeiling));
        }

        Map<String, Object> criteria = new LinkedHashMap<>();
        putIfNotNull(criteria, "position", positionSpec == null ? null : positionSpec.code());
        putIfNotNull(criteria, "minimum_position_score", positionSpec == null ? null : positionMinimum);
        putIfNotNull(criteria, "role", blank(roleName) ? null : roleName);
        putIfNotNull(criteria, "phase", blank(phase) ? null : phase);
        putIfNotNull(criteria, "max_age", maxAge);
        putIfNotNull(criteria, "min_ca", minCurrentAbility);
        putIfNotNull(criteria, "min_pa", minPotentialAbility);
        criteria.put("max_asking_price", priceCap);
        criteria.put("club_transfer_budget", budget);
        criteria.put("weekly_wage_ceiling", wageCeiling);
        criteria.put("reputation_margin", safeReputationMargin);
        criteria.put("minimum_time_at_current_club", minimumTime.toString());
        criteria.put("minimum_estimated_willingness", minimumWillingness.name().toLowerCase(Locale.ROOT));
        putIfNotNull(criteria, "transfer_listed", transferListed);
        putIfNotNull(criteria, "listed_for_loan", listedForLoan);
        criteria.put("transfer_agreed", effectiveTransferAgreed);
        putIfNotNull(criteria, "injured", injured);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("club", recruitmentClubMap(club));
        out.put("criteria", criteria);
        out.put("position_benchmark", positionBenchmark(positionSquad, positionSpec));
        if (!roleProfile.isEmpty()) {
            out.put("role_model", roleProfile.toMap());
        }
        out.put("candidate_pool_count", candidatePool.size());
        out.put("exclusions", Map.of(
                "over_price_ceiling", excludedByPrice,
                "below_estimated_willingness", excludedByWillingness,
                "verified_recruitment_blocker", excludedByVerifiedEvidence));
        out.put("returned", candidates.size());
        out.put("candidates", candidates);
        out.put("guidance", "Ranked estimates, not guaranteed transfers. An explicit max_asking_price is literal and may return players who require sales. asking_price=null means unknown, not free. Current salary is not an expected wage demand. Verified recruitment-board evidence overrides heuristic willingness.");
        return withSnapshot(out);
    }

    private List<PlayerEntity> allPlayers() {
        return players.findAllPlayerEntities();
    }

    private List<ClubEntity> allClubs() {
        return clubs.findAllClubs();
    }

    private ClubEntity requireClub(String clubName) {
        // The managed club is resolved by its RAM source address, not by name:
        // women's teams share a name with the men's club (e.g. "R. Madrid" vs
        // "R. Madrid (W)") and name + max reputation would pick the men's record.
        ManagedClubContext context = managedClubs == null ? null : managedClubs.current();
        if (blank(clubName) && context != null && context.state() == ManagedClubContext.State.NATIONAL_TEAM) {
            throw new IllegalArgumentException("The manager manages " + context.nationalTeam().name()
                    + " and has no managed club. Use fm27_get_national_team_context for player selection and tactics.");
        }
        if (blank(clubName) && context != null && context.state() == ManagedClubContext.State.UNEMPLOYED) {
            throw new IllegalArgumentException(context.message());
        }
        if (context != null && context.available() && context.clubAddress() != null
                && (blank(clubName) || equalsIgnoreCase(clubName, context.clubName()))) {
            Optional<ClubEntity> byAddress = clubs.findBySourceAddress(context.clubAddress());
            if (byAddress.isPresent()) {
                return byAddress.get();
            }
        }
        return allClubs().stream()
                .filter(club -> equalsIgnoreCase(club.getName(), clubName))
                .max(Comparator.comparingInt(club -> value(club.getReputation())))
                .or(() -> allClubs().stream()
                        .filter(club -> contains(club.getName(), clubName))
                        .max(Comparator.comparingInt(club -> value(club.getReputation()))))
                .orElseThrow(() -> new IllegalArgumentException("club not found: " + clubName));
    }

    private List<PlayerEntity> squadPlayers(ClubEntity club) {
        return allPlayers().stream()
                .filter(player -> belongsToClub(player, club))
                .toList();
    }

    private static Map<String, ClubEntity> clubsByName(List<ClubEntity> clubs) {
        Map<String, ClubEntity> out = new HashMap<>();
        for (ClubEntity club : clubs) {
            if (blank(club.getName())) {
                continue;
            }
            out.merge(normalize(club.getName()), club, (left, right) ->
                    value(right.getReputation()) > value(left.getReputation()) ? right : left);
        }
        return out;
    }

    private static List<PlayerEntity> currentSquad(List<PlayerEntity> players, ClubEntity club) {
        return players.stream()
                .filter(player -> playingClubMatches(player, club)
                        || (blank(player.getPlayingClub()) && player.getPlayingClubEntity() == null
                                && owningClubMatches(player, club)))
                .toList();
    }

    private static boolean belongsToClub(PlayerEntity player, ClubEntity club) {
        return owningClubMatches(player, club) || playingClubMatches(player, club);
    }

    // Prefer the RAM-linked club association when present; fall back to the
    // stored name only when it is absent (women's players share the men's
    // club base name, e.g. "R. Madrid" vs "R. Madrid (W)").
    private static boolean playingClubMatches(PlayerEntity player, ClubEntity club) {
        if (player.getPlayingClubEntity() != null) {
            return linkedTo(player.getPlayingClubEntity(), club);
        }
        return clubNameMatches(player.getPlayingClub(), club);
    }

    private static boolean owningClubMatches(PlayerEntity player, ClubEntity club) {
        if (player.getClubEntity() != null) {
            return linkedTo(player.getClubEntity(), club);
        }
        return clubNameMatches(player.getClub(), club);
    }

    private static boolean clubNameMatches(String playerClub, ClubEntity club) {
        return !blank(playerClub) && equalsIgnoreCase(playerClub, club.getName());
    }

    private static boolean linkedTo(ClubEntity playerClub, ClubEntity club) {
        if (playerClub == null) {
            return false;
        }
        if (playerClub.getSourceAddress() != null && club.getSourceAddress() != null) {
            return playerClub.getSourceAddress().equals(club.getSourceAddress());
        }
        return club.getId() != null && Objects.equals(playerClub.getId(), club.getId());
    }

    private static boolean sameGender(String playerGender, String clubGender) {
        return blank(playerGender) || blank(clubGender) || normalize(playerGender).equals(normalize(clubGender));
    }

    private static PositionSpec resolvePosition(String position) {
        if (blank(position)) {
            return null;
        }
        String key = normalize(position).replaceAll("[^a-z0-9]+", "");
        return switch (key) {
            case "gk", "goalkeeper" -> new PositionSpec("GK", "GOALKEEPER", "Goalkeeper");
            case "dl", "defenderleft", "leftback", "lb" -> new PositionSpec("DL", "DEFENDER_LEFT", "Full-Back / Wing-Back");
            case "dc", "cb", "defendercentral", "centraldefender", "centreback", "centerback" -> new PositionSpec("DC", "DEFENDER_CENTRAL", "Centre-Back");
            case "dr", "defenderright", "rightback", "rb" -> new PositionSpec("DR", "DEFENDER_RIGHT", "Full-Back / Wing-Back");
            case "wbl", "wingbackleft", "leftwingback", "lwb" -> new PositionSpec("WBL", "WING_BACK_LEFT", "Full-Back / Wing-Back");
            case "dmc", "dm", "defensivemidfielder" -> new PositionSpec("DMC", "DEFENSIVE_MIDFIELDER", "Defensive Midfielder");
            case "wbr", "wingbackright", "rightwingback", "rwb" -> new PositionSpec("WBR", "WING_BACK_RIGHT", "Full-Back / Wing-Back");
            case "ml", "midfielderleft", "leftmidfielder", "lm" -> new PositionSpec("ML", "MIDFIELDER_LEFT", "Wide Midfielder / Winger");
            case "mc", "cm", "midfieldercentral", "centralmidfielder" -> new PositionSpec("MC", "MIDFIELDER_CENTRAL", "Central Midfielder");
            case "mr", "midfielderright", "rightmidfielder", "rm" -> new PositionSpec("MR", "MIDFIELDER_RIGHT", "Wide Midfielder / Winger");
            case "aml", "attackingmidfielderleft", "leftwinger", "lw" -> new PositionSpec("AML", "ATTACKING_MIDFIELDER_LEFT", "Wide Midfielder / Winger");
            case "amc", "am", "attackingmidfieldercentral", "attackingmidfielder" -> new PositionSpec("AMC", "ATTACKING_MIDFIELDER_CENTRAL", "Attacking Midfielder");
            case "amr", "attackingmidfielderright", "rightwinger", "rw" -> new PositionSpec("AMR", "ATTACKING_MIDFIELDER_RIGHT", "Wide Midfielder / Winger");
            case "st", "striker", "forward", "cf", "centreforward", "centerforward" -> new PositionSpec("ST", "STRIKER", "Striker");
            default -> throw new IllegalArgumentException("unsupported position: " + position
                    + ". Use GK, DL, DC, DR, WBL, DMC, WBR, ML, MC, MR, AML, AMC, AMR or ST");
        };
    }

    private RoleProfile resolveRoleProfile(PositionSpec position, String roleName, String phase) {
        if (blank(roleName)) {
            return RoleProfile.empty();
        }
        List<RoleAttributeRow> positionRows = roleAttributeRows().stream()
                .filter(row -> position == null || equalsIgnoreCase(row.positionGroup(), position.positionGroup()))
                .filter(row -> blank(phase) || equalsIgnoreCase(row.phase(), phase))
                .toList();
        List<RoleAttributeRow> exactRows = positionRows.stream()
                .filter(row -> equalsIgnoreCase(row.roleName(), roleName))
                .toList();
        List<RoleAttributeRow> rows = exactRows.isEmpty()
                ? positionRows.stream().filter(row -> contains(row.roleName(), roleName)).toList()
                : exactRows;
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("role not found for " + position.positionGroup() + ": " + roleName);
        }

        Map<String, Integer> weights = new LinkedHashMap<>();
        List<String> roles = new ArrayList<>();
        List<String> primary = new ArrayList<>();
        List<String> secondary = new ArrayList<>();
        for (RoleAttributeRow row : rows) {
            String role = row.roleName() + " (" + row.phase() + ")";
            if (!roles.contains(role)) {
                roles.add(role);
            }
            String attribute = playerAttributeKey(row.attributeName());
            int weight = "primary".equalsIgnoreCase(row.attributePriority()) ? 2 : 1;
            weights.merge(attribute, weight, Math::max);
            List<String> target = weight == 2 ? primary : secondary;
            if (!target.contains(attribute)) {
                target.add(attribute);
            }
        }
        secondary.removeAll(primary);
        return new RoleProfile(roles, primary, secondary, weights);
    }

    private List<RoleAttributeRow> roleAttributeRows() {
        return jdbc.query("""
                        SELECT r.game, r.position_group, r.role_name, r.phase,
                               ra.attribute_priority, a.attribute_name, ra.sort_order
                        FROM fm_role r
                        JOIN fm_role_attribute ra ON ra.role_id = r.id
                        JOIN fm_attribute a ON a.id = ra.attribute_id
                        ORDER BY r.position_group, r.role_name, r.phase,
                                 CASE ra.attribute_priority WHEN 'primary' THEN 0 ELSE 1 END,
                                 ra.sort_order, a.attribute_name
                        """,
                (rs, rowNum) -> new RoleAttributeRow(
                        rs.getString("game"),
                        rs.getString("position_group"),
                        rs.getString("role_name"),
                        rs.getString("phase"),
                        rs.getString("attribute_priority"),
                        rs.getString("attribute_name"),
                        rs.getInt("sort_order")));
    }

    private static int positionScore(PlayerEntity player, PositionSpec position) {
        Object score = player.getColumnValue(position.column());
        return score instanceof Number number ? number.intValue() : 0;
    }

    private static int bestPositionScore(PlayerEntity player) {
        return AttributeDefinitions.POSITION_FIELDS.stream()
                .map(FmAiAssistentTools::columnName)
                .map(player::getColumnValue)
                .filter(Number.class::isInstance)
                .map(Number.class::cast)
                .mapToInt(Number::intValue)
                .max()
                .orElse(0);
    }

    private static long inferredWeeklyWageCeiling(List<PlayerEntity> squad, ClubEntity club) {
        long currentMaximum = squad.stream().map(PlayerEntity::getSalaryWeeklyRaw).filter(Objects::nonNull)
                .mapToLong(Integer::longValue).max().orElse(0L);
        long squadStructure = Math.round(currentMaximum * 1.25);
        long payrollStructure = squad.isEmpty() ? 0L : value(club.getPayrollBudget()) / squad.size() * 2L;
        return Math.max(squadStructure, payrollStructure);
    }

    private static Willingness willingness(
            PlayerEntity player,
            ClubEntity managingClub,
            ClubEntity sourceClub,
            int reputationMargin,
            Period minimumTimeAtCurrentClub) {
        int managingReputation = value(managingClub.getReputation());
        int playerGap = highestReputation(player) - managingReputation;
        int sourceGap = sourceClub == null ? 0 : value(sourceClub.getReputation()) - managingReputation;
        boolean listed = Boolean.TRUE.equals(player.getTransferListed()) || Boolean.TRUE.equals(player.getListedForLoan());
        boolean recentlyJoined = recentlyJoinedCurrentClub(player, minimumTimeAtCurrentClub);

        if (playerGap > reputationMargin + (listed ? 500 : 0)
                || (sourceGap > SOURCE_CLUB_REPUTATION_MARGIN && !listed)
                || (recentlyJoined && !listed)) {
            return Willingness.LOW;
        }
        if (playerGap > 0 || sourceGap > 250 || recentlyJoined) {
            return Willingness.MEDIUM;
        }
        return Willingness.HIGH;
    }

    private static RoleFit roleFit(PlayerEntity player, RoleProfile role) {
        if (role.isEmpty()) {
            return RoleFit.empty();
        }
        List<AttributeScore> scores = role.weights().entrySet().stream()
                .map(entry -> new AttributeScore(
                        entry.getKey(),
                        attributeScore(player, entry.getKey()),
                        entry.getValue()))
                .toList();
        int weightTotal = scores.stream().mapToInt(AttributeScore::weight).sum();
        double weightedTotal = scores.stream().mapToDouble(score -> score.score() * score.weight()).sum();
        Double fit = weightTotal == 0 ? null : round1(weightedTotal / weightTotal);
        List<String> strengths = scores.stream()
                .sorted(Comparator.comparingInt(AttributeScore::score).reversed().thenComparing(AttributeScore::name))
                .limit(3)
                .map(AttributeScore::compact)
                .toList();
        List<String> gaps = scores.stream()
                .sorted(Comparator.comparingInt(AttributeScore::score).thenComparing(AttributeScore::name))
                .limit(3)
                .map(AttributeScore::compact)
                .toList();
        return new RoleFit(fit, strengths, gaps);
    }

    private static int attributeScore(PlayerEntity player, String attribute) {
        Object value = player.getColumnValue(attribute.toUpperCase(Locale.ROOT));
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static double decisionScore(
            PlayerEntity player,
            int positionScore,
            int benchmarkCa,
            boolean priceKnown,
            boolean freeAgent,
            long priceCap,
            long wageCeiling,
            Willingness willingness,
            RoleFit roleFit) {
        double position = clamp(positionScore / 20.0);
        double ca = clamp(value(player.getCa()) / 200.0);
        double futureQuality = clamp(effectivePotential(player) / 200.0);
        double improvement = benchmarkCa <= 0 ? 1.0 : clamp((value(player.getCa()) - benchmarkCa + 25.0) / 50.0);
        double growth = clamp((effectivePotential(player) - value(player.getCa())) / 50.0);
        double age = ageScore(player);
        double price = freeAgent ? 1.0 : !priceKnown ? 0.35 : priceCap <= 0
                ? 0.0
                : clamp(1.0 - value(player.getAskingPrice()) / (double) priceCap);
        double wage = value(player.getSalaryWeeklyRaw()) == 0 ? 1.0 : wageCeiling <= 0
                ? 0.35
                : clamp(wageCeiling / (double) value(player.getSalaryWeeklyRaw()));
        double willingnessScore = willingness == Willingness.HIGH ? 1.0
                : willingness == Willingness.MEDIUM ? 0.6 : 0.25;

        if (roleFit.score() != null) {
            return round1(position * 15 + ca * 20 + futureQuality * 10 + improvement * 15 + growth * 5 + age * 5
                    + clamp(roleFit.score() / 20.0) * 20 + ((price + wage) / 2.0) * 5 + willingnessScore * 5);
        }
        return round1(position * 20 + ca * 25 + futureQuality * 10 + improvement * 15 + growth * 10 + age * 10
                + ((price + wage) / 2.0) * 5 + willingnessScore * 5);
    }

    private static Map<String, Object> recommendationMap(
            int rank,
            ScoredCandidate candidate,
            ClubEntity managingClub,
            int benchmarkCa,
            long priceCap,
            long wageCeiling) {
        PlayerEntity player = candidate.player();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rank", rank);
        out.put("score", candidate.decisionScore());
        out.put("score_components", decisionScoreComponents(candidate, benchmarkCa, priceCap, wageCeiling));
        out.put("player_unique_id", player.getUniqueId());
        out.put("name", player.getName());
        out.put("age", asInteger(player.getAge()));
        out.put("nationality", player.getNationality());
        out.put("club", player.getClub());
        out.put("position_score", candidate.positionScore());
        out.put("ca", player.getCa());
        out.put("pa", player.getPa());
        out.put("development_upside", effectivePotential(player) - value(player.getCa()));
        out.put("age_curve", ageCurve(player));
        out.put("ca_vs_squad_position_avg", value(player.getCa()) - benchmarkCa);
        if (candidate.roleFit().score() != null) {
            out.put("role_fit", candidate.roleFit().score());
            out.put("role_strengths", candidate.roleFit().strengths());
            out.put("role_gaps", candidate.roleFit().gaps());
        }
        out.put("asking_price", candidate.priceKnown() ? player.getAskingPrice() : null);
        long clubBudget = Math.max(0L, value(managingClub.getTransferBudget()));
        out.put("price_fit", candidate.freeAgent() ? "free_agent" : !candidate.priceKnown() ? "unknown"
                : value(player.getAskingPrice()) <= clubBudget ? "within_budget"
                : value(player.getAskingPrice()) <= priceCap ? "requires_sales" : "over_ceiling");
        out.put("salary_weekly", player.getSalaryWeeklyRaw());
        out.put("wage_fit", value(player.getSalaryWeeklyRaw()) <= wageCeiling);
        out.put("estimated_willingness", candidate.willingness().name().toLowerCase(Locale.ROOT));
        out.put("willingness", candidate.willingness().name().toLowerCase(Locale.ROOT));
        out.put("willingness_source", RecruitmentCaseService.verifiedInterest(candidate.evidence())
                ? "verified_recruitment_case" : "heuristic");
        out.put("willingness_confidence", RecruitmentCaseService.verifiedInterest(candidate.evidence()) ? "high" : "low");
        out.put("recruitment_evidence", recruitmentEvidenceMap(candidate.evidence()));
        out.put("player_reputation", highestReputation(player));
        out.put("reputation_gap", highestReputation(player) - value(managingClub.getReputation()));
        out.put("source_club_reputation", candidate.sourceClub() == null ? null : candidate.sourceClub().getReputation());
        out.put("joined_club", player.getJoinedClubDate());
        out.put("contract_end", player.getContractEndDate());
        out.put("transfer_listed", player.getTransferListed());
        out.put("loan_listed", player.getListedForLoan());
        out.put("injured", player.getInjured());
        out.put("signals", candidateSignals(candidate, benchmarkCa));
        return out;
    }

    private static Map<String, Object> decisionScoreComponents(
            ScoredCandidate candidate,
            int benchmarkCa,
            long priceCap,
            long wageCeiling) {
        PlayerEntity player = candidate.player();
        double position = clamp(candidate.positionScore() / 20.0);
        double ca = clamp(value(player.getCa()) / 200.0);
        double futureQuality = clamp(effectivePotential(player) / 200.0);
        double improvement = benchmarkCa <= 0 ? 1.0 : clamp((value(player.getCa()) - benchmarkCa + 25.0) / 50.0);
        double growth = clamp((effectivePotential(player) - value(player.getCa())) / 50.0);
        double age = ageScore(player);
        double price = candidate.freeAgent() ? 1.0 : !candidate.priceKnown() ? 0.35 : priceCap <= 0
                ? 0.0 : clamp(1.0 - value(player.getAskingPrice()) / (double) priceCap);
        double wage = value(player.getSalaryWeeklyRaw()) == 0 ? 1.0 : wageCeiling <= 0
                ? 0.35 : clamp(wageCeiling / (double) value(player.getSalaryWeeklyRaw()));
        double willingness = candidate.willingness() == Willingness.HIGH ? 1.0
                : candidate.willingness() == Willingness.MEDIUM ? 0.6 : 0.25;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("position", round1(position * (candidate.roleFit().score() == null ? 20 : 15)));
        out.put("current_ability", round1(ca * (candidate.roleFit().score() == null ? 25 : 20)));
        out.put("future_quality", round1(futureQuality * 10));
        out.put("squad_improvement", round1(improvement * 15));
        out.put("growth", round1(growth * (candidate.roleFit().score() == null ? 10 : 5)));
        out.put("age", round1(age * (candidate.roleFit().score() == null ? 10 : 5)));
        if (candidate.roleFit().score() != null) {
            out.put("role_fit", round1(clamp(candidate.roleFit().score() / 20.0) * 20));
        }
        out.put("price_and_current_wage", round1(((price + wage) / 2.0) * 5));
        out.put("estimated_willingness", round1(willingness * 5));
        return out;
    }

    private static Map<String, Object> recruitmentEvidenceMap(RecruitmentCaseEntity evidence) {
        if (evidence == null) {
            return Map.of("available", false);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", true);
        out.put("interest_status", evidence.getInterestStatus());
        out.put("deal_stage", evidence.getDealStage());
        out.put("quoted_fee", evidence.getQuotedFee());
        out.put("quoted_weekly_wage", evidence.getQuotedWeeklyWage());
        out.put("source", evidence.getSource());
        out.put("observed_game_date", evidence.getObservedGameDate());
        out.put("valid_until_game_date", evidence.getValidUntilGameDate());
        out.put("career_key", evidence.getCareerKey());
        out.put("updated_at", evidence.getUpdatedAt());
        return out;
    }

    private static List<String> candidateSignals(ScoredCandidate candidate, int benchmarkCa) {
        PlayerEntity player = candidate.player();
        List<String> signals = new ArrayList<>();
        signals.add(candidate.positionScore() >= 18 ? "natural_position" : "accomplished_position");
        int caDifference = value(player.getCa()) - benchmarkCa;
        if (benchmarkCa > 0) {
            signals.add("ca_vs_squad:" + signed(caDifference));
        }
        signals.add("development_upside:" + signed(effectivePotential(player) - value(player.getCa())));
        signals.add(candidate.freeAgent() ? "free_agent" : candidate.priceKnown() ? "price_known" : "price_unknown");
        if (Boolean.TRUE.equals(player.getTransferListed())) {
            signals.add("transfer_listed");
        }
        if (Boolean.TRUE.equals(player.getListedForLoan())) {
            signals.add("loan_listed");
        }
        if (Boolean.TRUE.equals(player.getInjured())) {
            signals.add("injured");
        }
        return signals;
    }

    private static Map<String, Object> recruitmentClubMap(ClubEntity club) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", club.getName());
        out.put("competition", club.getCompetition());
        out.put("nation", club.getNation());
        out.put("gender", club.getGender());
        out.put("reputation", club.getReputation());
        out.put("balance", club.getBalance());
        out.put("transfer_budget", club.getTransferBudget());
        out.put("payroll_budget_weekly", club.getPayrollBudget());
        return out;
    }

    private static Map<String, Object> positionBenchmark(List<PlayerEntity> squad, PositionSpec position) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("position", position == null ? "any" : position.code());
        out.put("players", squad.size());
        out.put("average_ca", averageInt(squad, PlayerEntity::getCa));
        out.put("first_team_average_ca", firstTeamAverageCa(squad));
        out.put("best_ca", squad.stream().map(PlayerEntity::getCa).filter(Objects::nonNull).max(Integer::compareTo).orElse(0));
        out.put("current_options", squad.stream()
                .sorted(Comparator.comparing((PlayerEntity player) -> value(player.getCa())).reversed())
                .limit(6)
                .map(player -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", player.getName());
                    row.put("age", asInteger(player.getAge()));
                    row.put("ca", player.getCa());
                    row.put("pa", player.getPa());
                    if (position != null) {
                        row.put("position_score", positionScore(player, position));
                    }
                    row.put("salary_weekly", player.getSalaryWeeklyRaw());
                    return row;
                })
                .toList());
        return out;
    }

    private static int firstTeamAverageCa(List<PlayerEntity> squad) {
        return (int) Math.round(squad.stream()
                .map(PlayerEntity::getCa)
                .filter(Objects::nonNull)
                .sorted(Comparator.reverseOrder())
                .limit(5)
                .mapToInt(Integer::intValue)
                .average()
                .orElse(0));
    }

    private static int effectivePotential(PlayerEntity player) {
        int ca = value(player.getCa());
        int availableGrowth = Math.max(0, value(player.getPa()) - ca);
        return ca + (int) Math.round(availableGrowth * developmentFactor(player));
    }

    private static double developmentFactor(PlayerEntity player) {
        int age = Optional.ofNullable(asInteger(player.getAge())).orElse(40);
        if (age <= 21) {
            return 1.0;
        }
        if (age == 22) {
            return 0.9;
        }
        if (age == 23) {
            return 0.8;
        }
        if (age == 24) {
            return 0.65;
        }
        if (age == 25) {
            return 0.5;
        }
        if (age == 26) {
            return 0.35;
        }
        if (age == 27) {
            return 0.2;
        }
        if (age == 28) {
            return 0.1;
        }
        return 0.0;
    }

    private static double ageScore(PlayerEntity player) {
        int age = Optional.ofNullable(asInteger(player.getAge())).orElse(40);
        if (age <= 20) {
            return 1.0;
        }
        if (age <= 23) {
            return 0.95;
        }
        if (age <= 26) {
            return 0.85;
        }
        if (age <= 29) {
            return 0.7;
        }
        if (age <= 32) {
            return 0.5;
        }
        if (age <= 35) {
            return 0.25;
        }
        return 0.05;
    }

    private static String ageCurve(PlayerEntity player) {
        int age = Optional.ofNullable(asInteger(player.getAge())).orElse(40);
        if (age <= 23) {
            return "developing";
        }
        if (age <= 29) {
            return "prime";
        }
        if (age <= 33) {
            return "late_prime";
        }
        return "veteran";
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private static String signed(int value) {
        return value >= 0 ? "+" + value : String.valueOf(value);
    }

    private Map<String, Object> playerSummaryMap(PlayerEntity player) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.putAll(PlayerMapper.fitnessMap(player));
        out.put("player_traits", player.getPlayerTraits());
        out.put("id", player.getId());
        out.put("unique_id", player.getUniqueId());
        out.put("name", player.getName());
        out.put("age", player.getAge());
        out.put("gender", player.getGender());
        out.put("nationality", player.getNationality());
        out.put("club", player.getClub());
        out.put("playing_club", player.getPlayingClub());
        out.put("playing_nation", playingNation(player));
        out.put("playing_competition", playingCompetition(player));
        out.put("position_text", PositionTextFormatter.format(player));
        out.put("ca", player.getCa());
        out.put("pa", player.getPa());
        out.put("asking_price", player.getAskingPrice());
        out.put("salary_weekly_raw", player.getSalaryWeeklyRaw());
        out.put("joined_club_date", player.getJoinedClubDate());
        out.put("transfer_listed", player.getTransferListed());
        out.put("listed_for_loan", player.getListedForLoan());
        out.put("transfer_agreed", player.getTransferAgreed());
        out.put("future_transfer_club", player.getFutureTransferClub());
        out.put("future_transfer_date", player.getFutureTransferDate());
        out.put("future_transfer_contract_end_date", player.getFutureTransferContractEndDate());
        out.put("injured", player.getInjured());
        out.put("injury", player.getInjury());
        out.put("injury_start_date", player.getInjuryStartDate());
        out.put("injury_light_training_days_remaining", player.getInjuryLightTrainingDaysRemaining());
        out.put("injury_full_training_days_remaining", player.getInjuryFullTrainingDaysRemaining());
        out.put("injury_min_days_remaining", player.getInjuryMinDaysRemaining());
        out.put("injury_max_days_remaining", player.getInjuryMaxDaysRemaining());
        out.put("injury_expected_return", player.getInjuryExpectedReturn());
        out.put("on_duty", player.getOnDuty());
        out.put("duty_start_date", player.getDutyStartDate());
        out.put("duty_end_date", player.getDutyEndDate());
        out.put("contract_end_date", player.getContractEndDate());
        out.put("current_reputation", player.getCurrentReputation());
        out.put("home_reputation", player.getHomeReputation());
        out.put("world_reputation", player.getWorldReputation());
        out.put("height_cm", player.getHeightCm());
        return out;
    }

    private Map<String, Object> playerFullMap(PlayerEntity player) {
        Map<String, Object> out = new LinkedHashMap<>(playerMapper.apply(player));
        out.put("POSITION_TEXT", PositionTextFormatter.format(player));
        out.put("POSITIONS", positionMap(player));
        out.put("ATTRIBUTES", attributeMap(player, AttributeDefinitions.VISIBLE_FIELDS));
        out.put("HIDDEN_ATTRIBUTES", attributeMap(player, AttributeDefinitions.HIDDEN_DIRECT_FIELDS));
        return out;
    }

    private Map<String, Object> clubMap(ClubEntity club) {
        Map<String, Object> out = new LinkedHashMap<>(club.toApiMap());
        out.put("ID", club.getId());
        out.put("NAME", club.getName());
        out.put("GENDER", club.getGender());
        out.put("COMPETITION", club.getCompetition());
        out.put("NATION", club.getNation());
        out.put("REPUTATION", club.getReputation());
        out.put("TRAINING_FACILITIES", club.getTrainingFacilities());
        out.put("YOUTH_FACILITIES", club.getYouthFacilities());
        out.put("YOUTH_COACHING", club.getYouthCoaching());
        out.put("YOUTH_RECRUITMENT", club.getYouthRecruitment());
        out.put("CORPORATE_FACILITIES", club.getCorporateFacilities());
        out.put("BALANCE", club.getBalance());
        out.put("TRANSFER_BUDGET", club.getTransferBudget());
        out.put("PAYROLL_BUDGET", club.getPayrollBudget());
        return out;
    }

    private Map<String, Object> squadSummary(List<PlayerEntity> squad) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("player_count", squad.size());
        out.put("average_ca", averageInt(squad, PlayerEntity::getCa));
        out.put("average_pa", averageInt(squad, PlayerEntity::getPa));
        out.put("max_ca", squad.stream().map(PlayerEntity::getCa).filter(Objects::nonNull).max(Integer::compareTo).orElse(0));
        out.put("max_pa", squad.stream().map(PlayerEntity::getPa).filter(Objects::nonNull).max(Integer::compareTo).orElse(0));
        out.put("under_24_high_potential_count", squad.stream()
                .filter(player -> inRange(asInteger(player.getAge()), null, 23))
                .filter(player -> value(player.getPa()) >= 150)
                .count());
        return out;
    }

    private static Map<String, Object> result(String key, List<Map<String, Object>> rows, int limit) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", rows.size());
        out.put("limit", limit);
        out.put(key, rows);
        return out;
    }

    private Map<String, Object> withSnapshot(Map<String, Object> out) {
        out.put("snapshot", snapshots.reference());
        return out;
    }

    private static Map<String, Object> positionMap(PlayerEntity player) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (FieldDef field : AttributeDefinitions.POSITION_FIELDS) {
            String column = columnName(field);
            Object score = player.getColumnValue(column);
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("score", score);
            value.put("text", PositionTextFormatter.positionLevelText(score));
            out.put(column, value);
        }
        return out;
    }

    private static Map<String, Object> attributeMap(PlayerEntity player, List<FieldDef> fields) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (FieldDef field : fields) {
            String column = columnName(field);
            out.put(column, player.getColumnValue(column));
        }
        return out;
    }

    private static String columnName(FieldDef field) {
        String name = field.name();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (Character.isUpperCase(ch) && i > 0) {
                out.append('_');
            }
            out.append(Character.toUpperCase(ch));
        }
        return out.toString();
    }

    private static String playerAttributeKey(String attributeName) {
        String normalized = attributeName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        normalized = normalized.replaceAll("^_+|_+$", "");
        return switch (normalized) {
            case "aerial_reach" -> "aerial_ability";
            case "jumping" -> "jumping_reach";
            case "team_work" -> "teamwork";
            case "free_kick_taking" -> "free_kicks";
            case "penalty_taking" -> "penalties";
            default -> normalized;
        };
    }

    private static String playerAttributeColumn(String attributeName) {
        return playerAttributeKey(attributeName).toUpperCase(Locale.ROOT);
    }

    private static boolean recentlyJoinedCurrentClub(PlayerEntity player, Period minimumTimeAtCurrentClub) {
        LocalDate joined = parseDate(player.getJoinedClubDate());
        LocalDate gameDate = parseDate(player.getAgeAsOf());
        if (joined == null || gameDate == null) {
            return false;
        }
        return joined.isAfter(gameDate.minus(minimumTimeAtCurrentClub));
    }

    private static Period parsePeriod(String value, Period defaultValue) {
        if (blank(value)) {
            return defaultValue;
        }
        String trimmed = value.trim().toUpperCase(Locale.ROOT);
        try {
            if (trimmed.chars().allMatch(Character::isDigit)) {
                return Period.ofDays(Integer.parseInt(trimmed));
            }
            if (trimmed.endsWith("D") && trimmed.substring(0, trimmed.length() - 1).chars().allMatch(Character::isDigit)) {
                return Period.ofDays(Integer.parseInt(trimmed.substring(0, trimmed.length() - 1)));
            }
            if (!trimmed.startsWith("P")) {
                trimmed = "P" + trimmed;
            }
            return Period.parse(trimmed);
        } catch (RuntimeException ex) {
            return defaultValue;
        }
    }

    private static Willingness parseWillingness(String value, Willingness fallback) {
        if (blank(value)) {
            return fallback;
        }
        try {
            return Willingness.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("minimumEstimatedWillingness must be high, medium or low");
        }
    }

    private static LocalDate parseDate(String value) {
        if (blank(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static int highestReputation(PlayerEntity player) {
        return Math.max(value(player.getWorldReputation()), Math.max(value(player.getCurrentReputation()), value(player.getHomeReputation())));
    }

    private static int averageInt(List<PlayerEntity> players, java.util.function.Function<PlayerEntity, Integer> value) {
        return (int) Math.round(players.stream()
                .map(value)
                .filter(Objects::nonNull)
                .mapToInt(Integer::intValue)
                .average()
                .orElse(0));
    }

    private static String playingNation(PlayerEntity player) {
        return Optional.ofNullable(player.getPlayingClubEntity()).map(ClubEntity::getNation).orElse(null);
    }

    private static String playingCompetition(PlayerEntity player) {
        return Optional.ofNullable(player.getPlayingClubEntity()).map(ClubEntity::getCompetition).orElse(null);
    }

    private static boolean contains(String value, String needle) {
        return blank(needle) || normalize(value).contains(normalize(needle));
    }

    private static boolean equalsIgnoreCase(String left, String right) {
        return blank(right) || normalize(left).equals(normalize(right));
    }

    private static boolean inRange(Integer value, Integer min, Integer max) {
        if (min == null && max == null) {
            return true;              // no filter requested: null value must not disqualify
        }
        return value != null && (min == null || value >= min) && (max == null || value <= max);
    }

    private static boolean matchesBoolean(Boolean value, Boolean expected) {
        return expected == null || Objects.equals(Boolean.TRUE.equals(value), expected);
    }

    private static boolean matchesPreferredFoot(PlayerEntity player, String preferredFoot) {
        if (blank(preferredFoot) || "either".equalsIgnoreCase(preferredFoot)) {
            return true;
        }
        int left = value(player.getLeftFoot());
        int right = value(player.getRightFoot());
        if ("left".equalsIgnoreCase(preferredFoot)) {
            return left > right;
        }
        if ("right".equalsIgnoreCase(preferredFoot)) {
            return right > left;
        }
        return false;
    }

    private static void validatePlayerSearchOptions(
            String preferredFoot,
            Map<String, Integer> minimumAttributes,
            String sortDirection,
            String detailLevel) {
        if (!blank(preferredFoot)
                && !Set.of("left", "right", "either").contains(preferredFoot.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("preferredFoot must be left, right or either");
        }
        if (!blank(sortDirection)
                && !Set.of("asc", "desc").contains(sortDirection.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("sortDirection must be asc or desc");
        }
        if (!blank(detailLevel)
                && !Set.of("compact", "full").contains(detailLevel.trim().toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("detailLevel must be compact or full");
        }
        if (minimumAttributes == null) {
            return;
        }
        Set<String> supported = AttributeDefinitions.VISIBLE_FIELDS.stream()
                .map(FmAiAssistentTools::columnName)
                .collect(java.util.stream.Collectors.toSet());
        minimumAttributes.forEach((name, value) -> {
            if (blank(name) || value == null) {
                throw new IllegalArgumentException("minimumAttributes requires non-null attribute names and values");
            }
            String column = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
            if (!supported.contains(column)) {
                throw new IllegalArgumentException("unsupported minimum attribute: " + name);
            }
            if (value < 1 || value > 20) {
                throw new IllegalArgumentException("minimum attribute values must be between 1 and 20");
            }
        });
    }

    private static boolean matchesMinimumAttributes(PlayerEntity player, Map<String, Integer> minimums) {
        if (minimums == null || minimums.isEmpty()) {
            return true;
        }
        for (Map.Entry<String, Integer> minimum : minimums.entrySet()) {
            if (blank(minimum.getKey()) || minimum.getValue() == null) {
                throw new IllegalArgumentException("minimumAttributes requires non-null attribute names and values");
            }
            String column = minimum.getKey().trim().toUpperCase(Locale.ROOT).replace(' ', '_');
            Object raw = player.getColumnValue(column);
            if (!(raw instanceof Number number) || number.intValue() < minimum.getValue()) {
                return false;
            }
        }
        return true;
    }

    private static Comparator<PlayerEntity> playerComparator(String sortBy, String sortDirection) {
        String key = blank(sortBy) ? "pa" : normalize(sortBy).replace(' ', '_');
        Comparator<PlayerEntity> comparator = switch (key) {
            case "ca", "current_ability" -> Comparator.comparingInt(player -> value(player.getCa()));
            case "asking_price", "price" -> Comparator.comparingLong(player -> value(player.getAskingPrice()));
            case "salary", "weekly_salary", "wage" -> Comparator.comparingInt(player -> value(player.getSalaryWeeklyRaw()));
            case "age" -> Comparator.comparingInt(player -> Optional.ofNullable(asInteger(player.getAge())).orElse(999));
            case "name" -> Comparator.comparing(PlayerEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "pa", "potential_ability" -> Comparator.comparingInt(player -> value(player.getPa()));
            default -> throw new IllegalArgumentException("sortBy must be pa, ca, asking_price, salary, age or name");
        };
        if (!"asc".equalsIgnoreCase(sortDirection)) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(PlayerEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
    }

    private static Map<String, Object> staffSummaryMap(StaffEntity staff) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("staff_unique_id", staff.getUniqueId());
        out.put("name", staff.getName());
        out.put("job", staff.getJob());
        out.put("club", staff.getClub());
        out.put("division", staff.getDivision());
        out.put("nationality", staff.getNationality());
        out.put("age", staff.getAge());
        out.put("ca", staff.getCa());
        out.put("pa", staff.getPa());
        out.put("world_reputation", staff.getWorldReputation());
        out.put("salary_weekly", staff.getSalaryWeeklyRaw());
        out.put("contract_end_date", staff.getContractEndDate());
        StaffRoleRatingCalculator.bestRating(staff)
                .ifPresent(rating -> out.put("best_coaching_role", rating.toApiMap()));
        return out;
    }

    private static Map<String, Object> staffSearchMap(StaffEntity staff, Map<String, Integer> requestedAttributes,
                                                       String coachingRole) {
        Map<String, Object> out = staffSummaryMap(staff);
        if (!requestedAttributes.isEmpty()) {
            Map<String, Object> attributes = new LinkedHashMap<>();
            requestedAttributes.keySet().forEach(key -> attributes.put(key, staff.value(key)));
            out.put("matching_attributes", attributes);
        }
        if (coachingRole != null && !coachingRole.isBlank()) {
            StaffRoleRatingCalculator.rating(staff, coachingRole)
                    .ifPresent(rating -> out.put("coaching_role_rating", rating.toApiMap()));
        }
        return out;
    }

    private static Comparator<StaffEntity> staffComparator(String sortBy, String sortDirection) {
        String key = blank(sortBy) ? "ca" : normalize(sortBy).replace(' ', '_');
        Comparator<StaffEntity> comparator;
        if ("name".equals(key)) {
            comparator = Comparator.comparing(StaffEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
        } else {
            Set<String> supported = new java.util.LinkedHashSet<>(StaffAttributeDefinitions.BY_KEY.keySet());
            supported.addAll(StaffRoleRatingCalculator.BY_KEY.keySet());
            supported.addAll(List.of("ca", "pa", "age", "salary", "salary_weekly", "world_reputation", "current_reputation"));
            if (!supported.contains(key)) {
                throw new IllegalArgumentException("unsupported staff sortBy: " + sortBy);
            }
            if (StaffRoleRatingCalculator.BY_KEY.containsKey(key)) {
                comparator = Comparator.comparingDouble(value -> StaffRoleRatingCalculator.rating(value, key)
                        .map(StaffRoleRatingCalculator.RoleRating::score20).orElse(Double.NEGATIVE_INFINITY));
            } else {
                String valueKey = "salary".equals(key) ? "salary_weekly" : key;
                comparator = Comparator.comparingLong(value -> {
                    Object raw = value.value(valueKey);
                    return raw instanceof Number number ? number.longValue() : Long.MIN_VALUE;
                });
            }
        }
        if (!"asc".equalsIgnoreCase(sortDirection)) {
            comparator = comparator.reversed();
        }
        return comparator.thenComparing(StaffEntity::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
    }

    private static void validateStaffAttributes(Map<String, Integer> attributes) {
        if (attributes == null) return;
        attributes.forEach((key, value) -> {
            String normalized = normalizeStaffAttribute(key);
            if (!StaffAttributeDefinitions.BY_KEY.containsKey(normalized)) {
                throw new IllegalArgumentException("unsupported staff attribute: " + key);
            }
            if (value == null || value < 1 || value > 20) {
                throw new IllegalArgumentException("staff attribute minimums must be between 1 and 20");
            }
        });
    }

    private static Map<String, Integer> normalizedStaffAttributes(Map<String, Integer> attributes) {
        if (attributes == null || attributes.isEmpty()) return Map.of();
        Map<String, Integer> out = new LinkedHashMap<>();
        attributes.forEach((key, value) -> out.put(normalizeStaffAttribute(key), value));
        return out;
    }

    private static String normalizeStaffAttribute(String key) {
        return key == null ? "" : normalize(key).replace(' ', '_').replace('-', '_');
    }

    private static LocalDate parseDate(String raw, String parameter) {
        if (blank(raw)) return null;
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException(parameter + " must use ISO-8601 yyyy-MM-dd");
        }
    }

    private static Integer asInteger(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static int safeLimit(Integer limit) {
        if (limit == null) {
            return DEFAULT_LIMIT;
        }
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }

    private static int value(Integer value) {
        return value == null ? 0 : value;
    }

    private static long value(Long value) {
        return value == null ? 0L : value;
    }

    private static void putIfNotNull(Map<String, Object> target, String key, Object value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace('ð', 'd')
                .replace('Ð', 'd')
                .toLowerCase(Locale.ROOT)
                .trim();
    }

    private record PositionSpec(String code, String column, String positionGroup) {
    }

    private record RoleProfile(
            List<String> roles,
            List<String> primary,
            List<String> secondary,
            Map<String, Integer> weights) {

        private static RoleProfile empty() {
            return new RoleProfile(List.of(), List.of(), List.of(), Map.of());
        }

        private boolean isEmpty() {
            return weights.isEmpty();
        }

        private Map<String, Object> toMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("roles", roles);
            out.put("primary", primary);
            out.put("secondary", secondary);
            return out;
        }
    }

    private record RoleFit(Double score, List<String> strengths, List<String> gaps) {
        private static RoleFit empty() {
            return new RoleFit(null, List.of(), List.of());
        }
    }

    private record AttributeScore(String name, int score, int weight) {
        private String compact() {
            return name + ":" + score;
        }
    }

    private record ScoredCandidate(
            PlayerEntity player,
            ClubEntity sourceClub,
            int positionScore,
            RoleFit roleFit,
            Willingness willingness,
            boolean priceKnown,
            boolean freeAgent,
            RecruitmentCaseEntity evidence,
            double decisionScore) {
    }

    private enum Willingness {
        HIGH,
        MEDIUM,
        LOW
    }

    private record RoleAttributeRow(
            String game,
            String positionGroup,
            String roleName,
            String phase,
            String attributePriority,
            String attributeName,
            int sortOrder) {
    }

    private record RoleKey(String game, String positionGroup, String roleName, String phase) {
    }

    private static final class RoleBucket {
        private final RoleKey key;
        private final List<Map<String, Object>> primaryAttributes = new java.util.ArrayList<>();
        private final List<Map<String, Object>> secondaryAttributes = new java.util.ArrayList<>();

        private RoleBucket(RoleKey key) {
            this.key = key;
        }

        private void add(RoleAttributeRow row) {
            Map<String, Object> attribute = new LinkedHashMap<>();
            attribute.put("name", row.attributeName());
            attribute.put("player_attribute_key", playerAttributeKey(row.attributeName()));
            attribute.put("player_attribute_column", playerAttributeColumn(row.attributeName()));
            attribute.put("sort_order", row.sortOrder());
            if ("primary".equalsIgnoreCase(row.attributePriority())) {
                primaryAttributes.add(attribute);
            } else {
                secondaryAttributes.add(attribute);
            }
        }

        private Map<String, Object> toMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("game", key.game());
            out.put("position_group", key.positionGroup());
            out.put("role_name", key.roleName());
            out.put("phase", key.phase());
            out.put("primary_attributes", primaryAttributes);
            out.put("secondary_attributes", secondaryAttributes);
            return out;
        }
    }
}
