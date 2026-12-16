package com.github.fmaiassistent.web.ui;

import com.github.fmaiassistent.domain.entity.ClubEntity;
import com.github.fmaiassistent.domain.entity.CompetitionEntity;
import com.github.fmaiassistent.domain.entity.FixtureEntity;
import com.github.fmaiassistent.domain.entity.PlayerEntity;
import com.github.fmaiassistent.domain.entity.StaffEntity;
import com.github.fmaiassistent.staff.StaffAttributeDefinitions;
import com.github.fmaiassistent.staff.StaffRoleRatingCalculator;
import com.github.fmaiassistent.service.*;
import com.github.fmaiassistent.recruitment.RecruitmentCaseService;
import com.github.fmaiassistent.shortlist.FmfShortlistFile;
import com.github.fmaiassistent.shortlist.ShortlistFileService;
import com.github.fmaiassistent.codex.CodexConversationService;
import com.github.fmaiassistent.antigravity.AntigravityConversationService;
import com.github.fmaiassistent.copilot.CopilotConversationService;
import com.github.fmaiassistent.managedclub.ManagedClubContextService;
import com.github.fmaiassistent.tactic.TacticContextService;
import com.github.fmaiassistent.snapshot.SnapshotStatusService;
import com.github.fmaiassistent.snapshot.RefreshCoordinator;
import com.github.fmaiassistent.domain.enums.MoneyCurrency;
import com.github.fmaiassistent.domain.enums.DesktopMemoryPreset;
import com.github.fmaiassistent.desktop.DesktopMemorySettings;
import com.github.fmaiassistent.domain.enums.ScoutingMode;
import com.github.fmaiassistent.repository.*;
import com.github.fmaiassistent.player.AttributeDefinitions;
import com.github.fmaiassistent.player.FieldDef;
import com.github.fmaiassistent.player.PositionTextFormatter;
import com.github.fmaiassistent.player.PlayerColumnNames;
import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.PollEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.provider.Query;
import com.vaadin.flow.data.provider.QuerySortOrder;
import com.vaadin.flow.data.provider.SortDirection;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import com.vaadin.flow.shared.Registration;

@Route("")
@PageTitle("FM AI Assistent")
@CssImport("./styles/main-view.css")
@CssImport("./styles/player-grid.css")
public class MainView extends VerticalLayout {
    private static final Set<String> NUMERIC_SORT_COLUMNS = Set.of(
            "ID", "CLUB_ID", "PLAYING_CLUB_ID", "CURRENT_REPUTATION", "HOME_REPUTATION", "WORLD_REPUTATION",
            "CA", "PA", "ASKING_PRICE", "ASKING_PRICE_RAW", "SALARY_PA", "SALARY_WEEKLY_RAW", "AGE", "HEIGHT_CM",
            "REPUTATION", "TRANSFER_BUDGET", "PAYROLL_BUDGET", "CURRENT_WAGES_INCLUDING_BONUSES", "TRAINING_FACILITIES", "YOUTH_FACILITIES",
            "YOUTH_COACHING", "YOUTH_RECRUITMENT", "CORPORATE_FACILITIES",
            "GOALKEEPER", "DEFENDER_LEFT", "DEFENDER_CENTRAL", "DEFENDER_RIGHT", "WING_BACK_LEFT",
            "DEFENSIVE_MIDFIELDER", "WING_BACK_RIGHT", "MIDFIELDER_LEFT", "MIDFIELDER_CENTRAL",
            "MIDFIELDER_RIGHT", "ATTACKING_MIDFIELDER_LEFT", "ATTACKING_MIDFIELDER_CENTRAL",
            "ATTACKING_MIDFIELDER_RIGHT", "STRIKER",
            "CROSSING", "DRIBBLING", "FINISHING", "HEADING", "LONG_SHOTS", "MARKING", "OFF_THE_BALL",
            "PASSING", "PENALTIES", "TACKLING", "VISION", "HANDLING", "AERIAL_ABILITY", "COMMAND_OF_AREA",
            "COMMUNICATION", "KICKING", "THROWING", "ANTICIPATION", "DECISIONS", "ONE_ON_ONES",
            "POSITIONING", "REFLEXES", "FIRST_TOUCH", "TECHNIQUE", "LEFT_FOOT", "RIGHT_FOOT", "FLAIR",
            "CORNERS", "TEAMWORK", "WORK_RATE", "LONG_THROWS", "ECCENTRICITY", "RUSHING_OUT",
            "TENDENCY_TO_PUNCH", "ACCELERATION", "FREE_KICKS", "STRENGTH", "STAMINA", "PACE",
            "JUMPING_REACH", "LEADERSHIP", "DIRTINESS", "BALANCE", "BRAVERY", "CONSISTENCY",
            "AGGRESSION", "AGILITY", "IMPORTANT_MATCHES", "INJURY_PRONENESS", "VERSATILITY",
            "NATURAL_FITNESS", "DETERMINATION", "COMPOSURE", "CONCENTRATION");
    private static final Set<String> MONEY_COLUMNS = Set.of(
            "ASKING_PRICE", "ASKING_PRICE_RAW", "SALARY_PA", "SALARY_WEEKLY_RAW",
            "BALANCE", "TRANSFER_BUDGET", "PAYROLL_BUDGET", "CURRENT_WAGES_INCLUDING_BONUSES");
    private static final int BADGE_POLL_INTERVAL_MS = 60_000;
    private static final int LOADING_POLL_INTERVAL_MS = 2_000;
    private static final Duration FRESHNESS_INTERVAL = Duration.ofMinutes(1);

    private final RefreshCoordinator refreshes;
    private final PlayerDatabaseService players;
    private final StaffDatabaseService staff;
    private final ClubDatabaseService clubs;
    private final CompetitionDatabaseService competitions;
    private final FixtureRepository fixtures;
    private final RecruitmentCaseService recruitment;
    private final AppSettingsService settings;
    private final ManagedClubContextService managedClubContexts;
    private final DesktopMemorySettings memorySettings;
    private final ScoutSettingsService scoutSettings;
    private final ScoutReportService scouting;
    private final SnapshotStatusService snapshots;
    private final ContractRepository contracts;
    private final ShortlistFileService shortlistFiles;
    private final UpdatePanel updatesDialog;

    private final Dialog loadingDialog = new Dialog();
    private final ProgressBar spinner = new ProgressBar();
    private final Span loadingPhase = new Span("Reading Football Manager memory");
    private final Button loadButton = new Button("Load data", VaadinIcon.DATABASE.create());
    private final Button freshnessBadge = new Button("Freshness unknown");
    private final Span managedClubWarning = new Span("Failed to load managed club");
    private final Span coefficientWarning = new Span("Failed to load club coefficients");
    private final Span fixtureWarning = new Span("Failed to load fixtures");
    private final Span optionalDataWarning = new Span("Some extra data unavailable");
    private final Button settingsButton = new Button(VaadinIcon.COG.create());
    private final Button filterButton = new Button("Filter", VaadinIcon.FILTER.create());
    private final Button uploadShortlistButton = new Button("Upload shortlist", VaadinIcon.UPLOAD.create());
    private final Button createShortlistButton = new Button("Create shortlist", VaadinIcon.DOWNLOAD.create());
    private final Button clearShortlistButton = new Button("Clear shortlist");
    private List<Long> shortlistPlayerIds;
    private String shortlistName;
    private final Button scoutAllButton = new Button("Scout all players in view", VaadinIcon.SEARCH.create());
    private final Dialog scoutingDialog = new Dialog();
    private final ProgressBar scoutingProgress = new ProgressBar();
    private final Span scoutingPhase = new Span();
    private final Button cancelScoutingButton = new Button("Cancel");
    private boolean scoutingCancellationRequested;
    private CompletableFuture<ScoutReportService.Result> scoutingTask;
    private final Span status = new Span();
    private Instant lastFreshnessPoll;
    private Boolean lastStale;
    private Registration pollRegistration;
    private final Tabs tabs = new Tabs();
    private final Div content = new Div();
    private final H1 workspaceTitle = new H1("Players");
    private final Span workspaceDescription = new Span("Find the right player for your next chapter.");
    private final Span workspaceSection = new Span("Scouting centre");
    private final Grid<PlayerEntity> playersGrid = new Grid<>();
    private final Grid<StaffEntity> staffGrid = new Grid<>();
    private final Grid<ClubEntity> clubsGrid = new Grid<>();
    private final Grid<CompetitionEntity> competitionsGrid = new Grid<>();
    private final Grid<FixtureEntity> fixturesGrid = new Grid<>();
    private final Select<com.github.fmaiassistent.managedclub.ManagedClubContext> fixturesManagerSelect = new Select<>();
    private Long fixturesManagerId;
    private boolean refreshingFixturesManagers;
    private final Grid<Map<String, Object>> recruitmentGrid = new Grid<>();
    private final AiAssistantView aiAssistant;

    private final Tab playersTab = new Tab("Players");
    private final Tab staffTab = new Tab("Staff");
    private final Tab clubsTab = new Tab("Clubs");
    private final Tab coefficientsTab = new Tab("Club coefficients");
    private final Tab competitionsTab = new Tab("Competitions");
    private final Tab fixturesTab = new Tab("Fixtures");
    private final Tab recruitmentTab = new Tab("Recruitment");
    private final Tab aiAssistantTab = new Tab("AI assistent");
    private PlayerFilterCriteria playerFilter = PlayerFilterCriteria.empty();
    private final Map<String, PlayerFilterCriteria> savedPlayerFilters = new LinkedHashMap<>();
    private StaffFilterCriteria staffFilter = StaffFilterCriteria.empty();
    private ClubFilterCriteria clubFilter = ClubFilterCriteria.empty();
    private CompetitionFilterCriteria competitionFilter = CompetitionFilterCriteria.empty();
    private MoneyCurrency currency;

    public MainView(
            RefreshCoordinator refreshes,
            PlayerDatabaseService players,
            StaffDatabaseService staff,
            ClubDatabaseService clubs,
            CompetitionDatabaseService competitions,
            FixtureRepository fixtures,
            AppSettingsService settings,
            DesktopMemorySettings memorySettings,
            ScoutSettingsService scoutSettings,
            ScoutReportService scouting,
            SnapshotStatusService snapshots,
            CodexConversationService codexConversations,
            AntigravityConversationService antigravityConversations,
            CopilotConversationService copilotConversations,
            OpenRouterSession openRouterSession,
            TacticContextService tacticContexts,
            ManagedClubContextService managedClubContexts,
            ShortlistFileService shortlistFiles,
            RecruitmentCaseService recruitment,
            ContractRepository contracts,
            com.github.fmaiassistent.update.UpdateCoordinator updates) {
        this.refreshes = refreshes;
        this.players = players;
        this.staff = staff;
        this.clubs = clubs;
        this.competitions = competitions;
        this.fixtures = fixtures;
        this.recruitment = recruitment;
        this.settings = settings;
        this.managedClubContexts = managedClubContexts;
        this.memorySettings = memorySettings;
        this.scoutSettings = scoutSettings;
        this.scouting = scouting;
        this.snapshots = snapshots;
        this.contracts = contracts;
        this.shortlistFiles = shortlistFiles;
        this.updatesDialog = new UpdatePanel(updates);
        this.aiAssistant = new AiAssistantView(
                codexConversations, antigravityConversations, copilotConversations,
                openRouterSession.conversations(),
                tacticContexts, managedClubContexts, shortlistFiles);
        this.currency = settings.currency();

        setSizeFull();
        setPadding(false);
        setSpacing(false);
        addClassName("main-view");
        content.addClassName("workspace-content");

        Div workspace = new Div(workspaceHeader(), content, workspaceFooter());
        workspace.addClassName("workspace");
        workspace.getElement().setAttribute("role", "main");
        workspace.getElement().setAttribute("aria-labelledby", "workspace-title");
        Div body = new Div(navigation(), workspace);
        body.addClassName("app-body");
        add(header(), body);
        expand(body);
        configureTabs();
        configureGrid(playersGrid);
        configureGrid(staffGrid);
        configureGrid(clubsGrid);
        configureGrid(competitionsGrid);
        configureGrid(fixturesGrid);
        fixturesManagerSelect.setLabel("Manager");
        fixturesManagerSelect.setWidth("min(440px, 100%)");
        fixturesManagerSelect.setItemLabelGenerator(manager -> manager.managerName() + " - "
                + (manager.available() ? manager.clubName() : manager.nationalTeamAvailable()
                ? manager.nationalTeam().name() : "Unemployed"));
        fixturesManagerSelect.addValueChangeListener(event -> {
            if (refreshingFixturesManagers || event.getValue() == null) return;
            fixturesManagerId = event.getValue().managerUniqueId();
            updateFixtureRows();
        });
        configureGrid(recruitmentGrid);
        configureLoadingDialog();
        configureScoutingDialog();
        playersGrid.addItemClickListener(event -> openPlayerDetailsDialog(event.getItem()));
        staffGrid.addItemClickListener(event -> openStaffDetailsDialog(event.getItem()));
        fixturesGrid.addItemClickListener(event -> openOpponentDetailsDialog(event.getItem()));
        clubsGrid.addItemClickListener(event -> {
            var club=event.getItem();var dialog=new Dialog();dialog.setHeaderTitle(display(club.getName()));
            dialog.setWidth("1100px");
            dialog.setHeight("min(850px, calc(100dvh - 32px))");
            dialog.setMaxWidth("calc(100vw - 32px)");
            dialog.getElement().getThemeList().add("professional-dialog");
            dialog.add(opponentClubView(club,club.getName()));
            dialog.getFooter().add(new Button("Close",e->dialog.close()));dialog.open();
        });
        updateStatus(null);
        showPlayers();
    }

    private Component header() {
        loadButton.addClickListener(event -> loadAllData());
        freshnessBadge.addClickListener(event -> refreshFreshnessBadge(true));
        freshnessBadge.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE);
        ContextMenu settingsMenu = new ContextMenu(settingsButton);
        settingsMenu.setOpenOnClick(true);
        settingsMenu.addItem("Settings", event -> openSettingsDialog());
        settingsMenu.addItem("Updates", event -> updatesDialog.open());
        filterButton.addClickListener(event -> openFilterDialog());
        loadButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        loadButton.addClassName("load-button");
        freshnessBadge.addClassName("freshness-badge");
        freshnessBadge.getElement().setAttribute("title", "Check whether the loaded FM27 data is current");
        freshnessBadge.getElement().setAttribute("aria-label", "Check data freshness");
        setBadge(FreshnessBadge.UNKNOWN);
        managedClubWarning.addClassNames("freshness-badge", "is-stale");
        managedClubWarning.getElement().setAttribute("role", "status");
        managedClubWarning.setVisible(false);
        coefficientWarning.addClassNames("freshness-badge", "is-stale");
        coefficientWarning.getElement().setAttribute("role", "status");
        coefficientWarning.setVisible(false);
        fixtureWarning.addClassNames("freshness-badge", "is-stale");
        fixtureWarning.getElement().setAttribute("role", "status");
        fixtureWarning.setVisible(false);
        optionalDataWarning.addClassNames("freshness-badge", "is-stale");
        optionalDataWarning.getElement().setAttribute("role", "status");
        optionalDataWarning.setVisible(false);
        filterButton.addClassName("filter-button");
        settingsButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE);
        settingsButton.addClassName("icon-button");
        settingsButton.setTooltipText("Settings and updates");
        settingsButton.getElement().setAttribute("aria-label", "Settings and updates");
        status.addClassName("app-status");

        Div brandIcon = new Div(new Span("FM"), new Span("27"));
        brandIcon.addClassName("brand-icon");
        Span product = new Span("FM AI Assistent");
        product.addClassName("brand-title");
        Span descriptor = new Span("Football Manager 27 companion");
        descriptor.addClassName("brand-descriptor");
        Div brandCopy = new Div(product, descriptor);
        brandCopy.addClassName("brand-copy");
        HorizontalLayout brand = new HorizontalLayout(brandIcon, brandCopy);
        brand.setAlignItems(Alignment.CENTER);
        brand.setSpacing(false);
        brand.addClassName("brand");

        HorizontalLayout actions = new HorizontalLayout(freshnessBadge, managedClubWarning, coefficientWarning, fixtureWarning, optionalDataWarning, loadButton, settingsButton);
        actions.setAlignItems(Alignment.CENTER);
        actions.setSpacing(false);
        actions.addClassName("app-actions");

        HorizontalLayout appBar = new HorizontalLayout(brand, actions);
        appBar.setWidthFull();
        appBar.setAlignItems(Alignment.CENTER);
        appBar.expand(brand);
        appBar.setPadding(false);
        appBar.setSpacing(false);
        appBar.addClassName("app-bar");

        Div header = new Div(appBar);
        header.addClassName("app-header");
        return header;
    }

    private Component navigation() {
        Span heading = new Span("Your workspace");
        heading.addClassName("navigation-heading");
        Span edition = new Span("FM27");
        edition.addClassName("navigation-edition");
        Span caption = new Span("Every decision starts here.");
        caption.addClassName("navigation-caption");
        Div footer = new Div(edition, caption);
        footer.addClassName("navigation-footer");
        Div navigation = new Div(heading, tabs, footer);
        navigation.addClassName("workspace-nav");
        navigation.getElement().setAttribute("role", "navigation");
        navigation.getElement().setAttribute("aria-label", "Main workspace");
        return navigation;
    }

    private Component workspaceHeader() {
        workspaceSection.addClassName("workspace-section");
        workspaceTitle.addClassName("workspace-title");
        workspaceTitle.setId("workspace-title");
        workspaceDescription.addClassName("workspace-description");
        Div heading = new Div(workspaceSection, workspaceTitle, workspaceDescription);
        heading.addClassName("workspace-heading-copy");
        uploadShortlistButton.addClickListener(event -> openShortlistUploadDialog());
        createShortlistButton.addClickListener(event -> openShortlistCreationDialog());
        clearShortlistButton.setVisible(false);
        clearShortlistButton.addClickListener(event -> {
            shortlistPlayerIds = null;
            shortlistName = null;
            clearShortlistButton.setVisible(false);
            updateStatus(null);
            showPlayers();
        });
        scoutAllButton.setTooltipText("Create scout reports for all players matching the current filters, across all pages");
        scoutAllButton.setEnabled(scouting.isSupported() && !scouting.isRunning());
        scoutAllButton.addClickListener(event -> confirmBulkScouting());
        HorizontalLayout actions = new HorizontalLayout(uploadShortlistButton, createShortlistButton,
                clearShortlistButton, scoutAllButton, filterButton);
        actions.setAlignItems(Alignment.CENTER);
        actions.getStyle().set("flex-wrap", "wrap").set("justify-content", "flex-end");
        Div header = new Div(heading, actions);
        header.addClassName("workspace-heading");
        return header;
    }

    private Component workspaceFooter() {
        Span source = new Span("FM27 snapshot");
        source.addClassName("snapshot-source");
        Div footer = new Div(source, status);
        footer.addClassName("workspace-footer");
        footer.getElement().setAttribute("aria-label", "Loaded data summary");
        return footer;
    }

    private void updateWorkspaceHeading(Tab selected) {
        workspaceTitle.setText(selected.getLabel());
        if (selected == aiAssistantTab) {
            workspaceSection.setText("Manager's office");
            workspaceDescription.setText("Turn your squad, tactic and shortlist into a plan.");
        } else if (selected == recruitmentTab) {
            workspaceSection.setText("Scouting centre");
            workspaceDescription.setText("Keep your targets and recruitment decisions in one place.");
        } else if (selected == fixturesTab) {
            workspaceSection.setText("Match centre");
            workspaceDescription.setText("Know the schedule. Get to know the opposition.");
        } else {
            workspaceSection.setText(selected == playersTab || selected == staffTab ? "Scouting centre" : "World football");
            workspaceDescription.setText(selected == playersTab ? "Find the right player for your next chapter."
                    : selected == staffTab ? "Build the team behind your team."
                    : selected == clubsTab ? "Explore clubs, finances and facilities."
                    : selected == coefficientsTab ? "See where clubs stand in continental football."
                    : "Explore the competitions in your loaded world.");
        }
    }

    private void configureTabs() {
        tabs.add(playersTab, staffTab, clubsTab, coefficientsTab, competitionsTab, fixturesTab, recruitmentTab, aiAssistantTab);
        tabs.setWidthFull();
        tabs.setOrientation(Tabs.Orientation.VERTICAL);
        tabs.getElement().setAttribute("aria-label", "Workspace sections");
        tabs.addClassName("workspace-tabs");
        playersTab.addComponentAsFirst(VaadinIcon.USERS.create());
        staffTab.addComponentAsFirst(VaadinIcon.USER_STAR.create());
        clubsTab.addComponentAsFirst(VaadinIcon.OFFICE.create());
        coefficientsTab.addComponentAsFirst(VaadinIcon.CHART.create());
        competitionsTab.addComponentAsFirst(VaadinIcon.TROPHY.create());
        fixturesTab.addComponentAsFirst(VaadinIcon.CALENDAR.create());
        recruitmentTab.addComponentAsFirst(VaadinIcon.CLIPBOARD_TEXT.create());
        aiAssistantTab.addComponentAsFirst(VaadinIcon.CHAT.create());
        tabs.addSelectedChangeListener(event -> {
            updateWorkspaceHeading(event.getSelectedTab());
            uploadShortlistButton.setVisible(event.getSelectedTab() == playersTab);
            createShortlistButton.setVisible(event.getSelectedTab() == playersTab);
            clearShortlistButton.setVisible(event.getSelectedTab() == playersTab && shortlistPlayerIds != null);
            scoutAllButton.setVisible(event.getSelectedTab() == playersTab);
            filterButton.setVisible(event.getSelectedTab() == playersTab
                    || event.getSelectedTab() == staffTab
                    || event.getSelectedTab() == clubsTab
                    || event.getSelectedTab() == competitionsTab);
            if (event.getSelectedTab() == playersTab) {
                showPlayers();
            } else if (event.getSelectedTab() == staffTab) {
                showStaff();
            } else if (event.getSelectedTab() == clubsTab) {
                showClubs();
            } else if (event.getSelectedTab() == coefficientsTab) {
                showClubCoefficients();
            } else if (event.getSelectedTab() == competitionsTab) {
                showCompetitions();
            } else if (event.getSelectedTab() == fixturesTab) {
                showFixtures();
            } else if (event.getSelectedTab() == recruitmentTab) {
                showRecruitment();
            } else {
                showAiAssistant();
            }
        });
        tabs.getChildren().forEach(tab -> tab.getElement().setAttribute("title", ((Tab) tab).getLabel()));
    }

    private void configureGrid(Grid<?> grid) {
        grid.setSizeFull();
        grid.setColumnReorderingAllowed(true);
        grid.addThemeVariants(GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_ROW_STRIPES);
        grid.addClassName("data-grid");
    }

    private void loadAllData() {
        UI ui = UI.getCurrent();
        loadButton.setEnabled(false);
        loadButton.setText("Loading...");
        loadButton.setIcon(VaadinIcon.REFRESH.create());
        loadButton.addClassName("is-loading");
        loadingPhase.setText("Starting FM27 memory read...");
        loadingDialog.open();
        ui.setPollInterval(LOADING_POLL_INTERVAL_MS);

        refreshes.refresh(
                        null,
                        DatabaseLoadAllService.LoadAllResult.defaultBuild(),
                        null)
                .thenAccept(result -> ui.access(() -> {
                    updateStatus(result);
                    aiAssistant.refreshManagedClubContext();
                    refreshSelectedTab();

                    Notification.show(
                            "Loaded RAM data",
                            3000,
                            Notification.Position.TOP_CENTER
                    );
                }))
                .exceptionally(ex -> {
                    ui.access(() -> {
                        aiAssistant.refreshManagedClubContext();
                        Throwable cause = ex instanceof CompletionException && ex.getCause() != null
                                ? ex.getCause()
                                : ex;
                        String message = cause.getMessage() == null
                                ? cause.getClass().getSimpleName() : cause.getMessage();
                        status.setText("Load failed: " + message);
                        Notification.show(
                                "Load failed: " + message,
                                8000,
                                Notification.Position.TOP_CENTER
                        );
                    });

                    return null;
                })
                .whenComplete((result, ex) -> ui.access(() -> {
                    loadingDialog.close();
                    ui.setPollInterval(1000);
                    refreshFreshnessBadge(false);
                    loadButton.setEnabled(true);
                    loadButton.setText("Load data");
                    loadButton.setIcon(VaadinIcon.DATABASE.create());
                    loadButton.removeClassName("is-loading");
                }));
    }

    private void configureScoutingDialog() {
        scoutingDialog.setHeaderTitle("Creating scout reports");
        scoutingDialog.setCloseOnEsc(false);
        scoutingDialog.setCloseOnOutsideClick(false);
        scoutingDialog.setWidth("440px");
        scoutingDialog.setMaxWidth("calc(100vw - 32px)");
        scoutingPhase.getElement().setAttribute("aria-live", "polite");
        scoutingProgress.setIndeterminate(true);
        scoutingDialog.add(new VerticalLayout(scoutingPhase, scoutingProgress));
        cancelScoutingButton.addClickListener(event -> {
            if (scoutingTask != null && scouting.cancel(scoutingTask)) {
                scoutingCancellationRequested = true;
                cancelScoutingButton.setText("Cancelling...");
                cancelScoutingButton.setEnabled(false);
            }
            updateScoutingProgress();
        });
        scoutingDialog.getFooter().add(cancelScoutingButton);
    }

    private void confirmBulkScouting() {
        PlayerFilterCriteria capturedFilter = playerFilter;
        if (shortlistPlayerIds != null) {
            var provider = playersGrid.getDataProvider();
            int count = provider.size(new Query<>());
            List<Long> targets = count == 0 ? List.of() : provider.fetch(new Query<>(
                    0, count, playersGrid.getDataCommunicator().getBackEndSorting(), null, null))
                    .map(PlayerEntity::getUniqueId).toList();
            confirmBulkScouting(targets.size(), () -> scouting.scoutPlayers(targets));
            return;
        }
        long count = players.countPlayers(capturedFilter);
        confirmBulkScouting(count, () -> scouting.scoutFiltered(capturedFilter));
    }

    private void confirmBulkScouting(long count,
            java.util.function.Supplier<CompletableFuture<ScoutReportService.Result>> action) {
        if (count <= 100 || !scoutSettings.warnForLargeBatch()) {
            startScouting(action);
            return;
        }
        Dialog confirmation = new Dialog();
        confirmation.setHeaderTitle("Scout " + count + " players?");
        confirmation.setWidth("440px");
        confirmation.setMaxWidth("calc(100vw - 32px)");
        Checkbox suppressWarning = new Checkbox("Don't show again");
        confirmation.add(new VerticalLayout(
                new Span("Creating scout reports for " + count + " players can take a long time. You can cancel scouting after the current report finishes. FM keeps up to 100 entries in the scouting centre; completed reports remain available on player profiles."),
                suppressWarning));
        Button proceed = new Button("Continue", event -> {
            if (suppressWarning.getValue()) {
                scoutSettings.saveWarnForLargeBatch(false);
            }
            confirmation.close();
            startScouting(action);
        });
        proceed.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        confirmation.getFooter().add(new Button("Cancel", event -> confirmation.close()), proceed);
        confirmation.open();
    }

    private void startScouting(java.util.function.Supplier<CompletableFuture<ScoutReportService.Result>> action) {
        if (scoutingTask != null || scouting.isRunning()) {
            Notification.show("Scouting is already running", 3000, Notification.Position.TOP_CENTER);
            return;
        }
        try {
            scoutingTask = Objects.requireNonNull(action.get());
            scoutingCancellationRequested = false;
            cancelScoutingButton.setText("Cancel");
            cancelScoutingButton.setEnabled(true);
            scoutAllButton.setEnabled(false);
            scoutAllButton.setText("Scouting...");
            scoutAllButton.addClassName("is-loading");
            loadButton.setEnabled(false);
            scoutingProgress.setIndeterminate(true);
            scoutingPhase.setText("Preparing scout reports...");
            scoutingDialog.open();
            getUI().ifPresent(ui -> ui.setPollInterval(LOADING_POLL_INTERVAL_MS));
            updateScoutingProgress();
        } catch (RuntimeException exception) {
            scoutingTask = null;
            Notification.show("Scouting failed: " + exception.getMessage(), 8000, Notification.Position.TOP_CENTER);
        }
    }

    private void updateScoutingProgress() {
        if (scoutingTask == null) {
            scoutAllButton.setEnabled(scouting.isSupported() && !scouting.isRunning());
            return;
        }
        ScoutReportService.Progress progress = scouting.progress();
        if (progress != null) {
            scoutingPhase.setText(scoutingCancellationRequested
                    ? "Finishing the current report before stopping..." : progress.message());
            scoutingProgress.setIndeterminate(progress.total() <= 0);
            if (progress.total() > 0) {
                scoutingProgress.setValue(Math.clamp((double) progress.completed() / progress.total(), 0, 1));
            }
        }
        if (!scoutingTask.isDone()) {
            return;
        }
        try {
            ScoutReportService.Result result = scoutingTask.join();
            Notification.show((result.cancelled() ? "Scouting cancelled: " : "Scout reports: ")
                    + result.created() + " created, " + result.updated()
                    + " updated, " + result.skipped() + " skipped", 6000, Notification.Position.TOP_CENTER);
        } catch (CompletionException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            Notification.show("Scouting failed: " + cause.getMessage(), 8000, Notification.Position.TOP_CENTER);
        } finally {
            scoutingTask = null;
            scoutingDialog.close();
            scoutAllButton.setText("Scout all players in view");
            scoutAllButton.removeClassName("is-loading");
            scoutAllButton.setEnabled(scouting.isSupported() && !scouting.isRunning());
            loadButton.setEnabled(true);
            getUI().ifPresent(ui -> ui.setPollInterval(loadingDialog.isOpened()
                    ? LOADING_POLL_INTERVAL_MS : 1000));
        }
    }

    private void refreshFreshnessBadge(boolean manual) {
        snapshots.statusAsync(true)
                .thenAccept(snapshot -> getUI().ifPresent(ui -> ui.access(() -> applyFreshness(snapshot, manual))))
                .exceptionally(exception -> {
                    getUI().ifPresent(ui -> ui.access(() -> {
                        if (manual) {
                            Notification.show(
                                    "Freshness check failed: " + exception.getMessage(),
                                    5000,
                                    Notification.Position.TOP_CENTER);
                        }
                        setBadge(FreshnessBadge.UNKNOWN);
                    }));
                    return null;
                })
                .whenComplete((ignored, exception) -> lastFreshnessPoll = Instant.now());
    }

    private void applyFreshness(Map<String, Object> snapshot, boolean manual) {
        String optionalWarnings = Objects.toString(snapshot.get("optional_data_warnings"), "");
        optionalDataWarning.setVisible("loaded".equals(snapshot.get("state")) && !optionalWarnings.isBlank());
        optionalDataWarning.getElement().setAttribute("title", optionalWarnings);
        optionalDataWarning.getElement().setAttribute("aria-label", optionalWarnings.isBlank()
                ? optionalDataWarning.getText() : optionalDataWarning.getText() + ": " + optionalWarnings);
        String fixtureFailure = Objects.toString(snapshot.get("fixtures_failure"), "");
        fixtureWarning.setVisible("loaded".equals(snapshot.get("state")) && !fixtureFailure.isBlank());
        fixtureWarning.getElement().setAttribute("title", fixtureFailure);
        String coefficientFailure = Objects.toString(snapshot.get("uefa_coefficients_failure"), "");
        coefficientWarning.setVisible("loaded".equals(snapshot.get("state")) && !coefficientFailure.isBlank());
        coefficientWarning.getElement().setAttribute("title", coefficientFailure);
        managedClubWarning.setVisible("loaded".equals(snapshot.get("state"))
                && "unavailable".equals(snapshot.get("managed_club_state")));
        managedClubWarning.getElement().setAttribute("title",
                Objects.toString(snapshot.get("managed_club_message"), "Managed-club extraction failed"));
        FreshnessBadge badge = badgeFor(snapshot);
        setBadge(badge);
        Boolean stale = (Boolean) snapshot.get("stale");
        String liveDate = Objects.toString(snapshot.get("live_game_date"), "unknown");
        String loadedDate = Objects.toString(snapshot.get("game_date"), "unknown");
        if (manual) {
            if (Boolean.TRUE.equals(stale)) {
                status.setText("Data stale | Loaded " + loadedDate + " | FM " + liveDate);
                Notification.show(
                        "FM27 has changed since the last load. Select Load data before asking for decisions.",
                        7000,
                        Notification.Position.TOP_CENTER);
            } else if (Boolean.FALSE.equals(stale)) {
                status.setText("Data current | Game date " + loadedDate);
                Notification.show("Loaded FM27 snapshot is current", 2500, Notification.Position.TOP_CENTER);
            } else {
                status.setText("Data freshness unverified | Loaded " + loadedDate);
                Notification.show(
                        "Could not verify the live FM27 game date. The loaded snapshot was left unchanged.",
                        5000,
                        Notification.Position.TOP_CENTER);
            }
        } else if (Boolean.TRUE.equals(stale) && !Boolean.TRUE.equals(lastStale)) {
            Notification.show(
                    "FM27 has changed since the last load. Select Load data before asking for decisions.",
                    7000,
                    Notification.Position.TOP_CENTER);
        }
        lastStale = stale;
    }

    static FreshnessBadge badgeFor(Map<String, Object> snapshot) {
        if (!"loaded".equals(snapshot.get("state"))) {
            return FreshnessBadge.EMPTY;
        }
        Boolean stale = (Boolean) snapshot.get("stale");
        if (Boolean.TRUE.equals(stale)) {
            return FreshnessBadge.STALE;
        }
        if (Boolean.FALSE.equals(stale)) {
            return FreshnessBadge.CURRENT;
        }
        return FreshnessBadge.UNKNOWN;
    }

    private void setBadge(FreshnessBadge badge) {
        freshnessBadge.setText(switch (badge) {
            case CURRENT -> "Data current";
            case STALE -> "Data stale — reload";
            case UNKNOWN -> "Freshness unknown";
            case EMPTY -> "No data loaded";
        });
        freshnessBadge.getElement().getClassList().remove("is-current");
        freshnessBadge.getElement().getClassList().remove("is-stale");
        freshnessBadge.getElement().getClassList().remove("is-unknown");
        freshnessBadge.getElement().getClassList().remove("is-empty");
        freshnessBadge.getElement().getClassList().add(switch (badge) {
            case CURRENT -> "is-current";
            case STALE -> "is-stale";
            case UNKNOWN -> "is-unknown";
            case EMPTY -> "is-empty";
        });
    }

    enum FreshnessBadge {
        CURRENT,
        STALE,
        UNKNOWN,
        EMPTY
    }

    @Override
    protected void onAttach(AttachEvent event) {
        super.onAttach(event);
        getUI().ifPresent(ui -> {
            ui.getElement().setAttribute("theme", "dark");
            ui.setPollInterval(1000);
            if (pollRegistration == null) {
                pollRegistration = ui.addPollListener(this::onPoll);
            }
        });
        lastFreshnessPoll = Instant.now();
        refreshFreshnessBadge(false);
    }

    @Override
    protected void onDetach(DetachEvent event) {
        if (pollRegistration != null) {
            pollRegistration.remove();
            pollRegistration = null;
        }
        super.onDetach(event);
    }

    private void onPoll(PollEvent event) {
        updatesDialog.refresh();
        updateScoutingProgress();
        if (scoutingTask != null) {
            return;
        }
        if (loadingDialog.isOpened()) {
            updateLoadingPhase();
            return;
        }
        if (lastFreshnessPoll != null
                && Duration.between(lastFreshnessPoll, Instant.now()).compareTo(FRESHNESS_INTERVAL) < 0) {
            return;
        }
        refreshFreshnessBadge(false);
    }

    private void updateLoadingPhase() {
        String phase = refreshes.phase();
        if (phase != null && !phase.isBlank()) {
            loadingPhase.setText(phase + "...");
        }
    }

    private void refreshSelectedTab() {
        if (tabs.getSelectedTab() == playersTab) {
            showPlayers();
        } else if (tabs.getSelectedTab() == staffTab) {
            showStaff();
        } else if (tabs.getSelectedTab() == clubsTab) {
            showClubs();
        } else if (tabs.getSelectedTab() == coefficientsTab) {
            showClubCoefficients();
        } else if (tabs.getSelectedTab() == competitionsTab) {
            showCompetitions();
        } else if (tabs.getSelectedTab() == fixturesTab) {
            showFixtures();
        } else if (tabs.getSelectedTab() == recruitmentTab) {
            showRecruitment();
        } else {
            showAiAssistant();
        }
    }

    private void showAiAssistant() {
        content.removeAll();
        content.removeClassName("data-workspace");
        content.setSizeFull();
        content.add(aiAssistant);
    }

    private void showPlayers() {
        List<PlayerColumn> columns = List.of(
                new PlayerColumn("NAME", "Name", PlayerEntity::getName),
                new PlayerColumn("AGE", "Age", PlayerEntity::getAge),
                new PlayerColumn("HEIGHT_CM", "Height (cm)", PlayerEntity::getHeightCm),
                new PlayerColumn("NATIONALITY", "Nationality", PlayerEntity::getNationality),
                new PlayerColumn("CLUB", "Club", PlayerEntity::getClub),
                new PlayerColumn("PLAYING_CLUB", "Playing Club", PlayerEntity::getPlayingClub),
                new PlayerColumn("POSITION", "Position", PositionTextFormatter::format),
                new PlayerColumn("CA", "Current Ability", PlayerEntity::getCa),
                new PlayerColumn("PA", "Potential Ability", PlayerEntity::getPa),
                new PlayerColumn("SALARY_WEEKLY_RAW", "Salary Weekly", PlayerEntity::getSalaryWeeklyRaw),
                new PlayerColumn("ASKING_PRICE", "Asking Price", PlayerEntity::getAskingPrice),
                new PlayerColumn("CONTRACT_END_DATE", "Contract End Date", PlayerEntity::getContractEndDate),
                new PlayerColumn("TRANSFER_LISTED", "Transfer Listed", PlayerEntity::getTransferListed),
                new PlayerColumn("LISTED_FOR_LOAN", "Listed For Loan", PlayerEntity::getListedForLoan),
                new PlayerColumn("TRANSFER_AGREED", "Transfer Agreed", PlayerEntity::getTransferAgreed),
                new PlayerColumn("FUTURE_TRANSFER_CLUB", "Future Transfer Club", PlayerEntity::getFutureTransferClub),
                new PlayerColumn("FUTURE_TRANSFER_DATE", "Future Transfer Date", PlayerEntity::getFutureTransferDate),
                new PlayerColumn("FUTURE_TRANSFER_CONTRACT_END_DATE", "Future Contract End", PlayerEntity::getFutureTransferContractEndDate),
                new PlayerColumn("INJURED", "Injured", PlayerEntity::getInjured),
                new PlayerColumn("MATCH_LOAD", "Match Load", PlayerEntity::getMatchLoad),
                new PlayerColumn("TRAINING_LOAD", "Training Load", PlayerEntity::getTrainingLoad),
                new PlayerColumn("INJURY_SUSCEPTIBILITY", "Injury Susceptibility", PlayerEntity::getInjurySusceptibility),
                new PlayerColumn("CONDITION", "Condition", PlayerEntity::getCondition),
                new PlayerColumn("SHARPNESS", "Sharpness", PlayerEntity::getSharpness),
                new PlayerColumn("OVERALL_RISK", "Overall Risk", PlayerEntity::getOverallRisk),
                new PlayerColumn("FATIGUE", "Fatigue (raw)", PlayerEntity::getFatigue),
                new PlayerColumn("ON_DUTY", "On Duty", PlayerEntity::getOnDuty),
                new PlayerColumn("INJURY", "Injury", PlayerEntity::getInjury),
                new PlayerColumn("INJURY_LIGHT_TRAINING_DAYS_REMAINING", "Light Training Days", PlayerEntity::getInjuryLightTrainingDaysRemaining),
                new PlayerColumn("INJURY_FULL_TRAINING_DAYS_REMAINING", "Full Training Days", PlayerEntity::getInjuryFullTrainingDaysRemaining),
                new PlayerColumn("INJURY_EXPECTED_RETURN", "Expected Return", PlayerEntity::getInjuryExpectedReturn),
                new PlayerColumn("CURRENT_REPUTATION", "Current Reputation", PlayerEntity::getCurrentReputation),
                new PlayerColumn("HOME_REPUTATION", "Home Reputation", PlayerEntity::getHomeReputation),
                new PlayerColumn("WORLD_REPUTATION", "World Reputation", PlayerEntity::getWorldReputation));
        PlayerFilterCriteria activeFilter = playerFilter;
        setPlayerGrid(columns, activeFilter);
        setFilterActive(!playerFilter.isEmpty());
        if (shortlistPlayerIds != null) {
            long loaded = players.countPlayers(PlayerFilterCriteria.empty(), shortlistPlayerIds);
            long showing = activeFilter.isEmpty() ? loaded : players.countPlayers(activeFilter, shortlistPlayerIds);
            status.setText("Shortlist: " + shortlistName + " | Showing " + showing + " players | "
                    + loaded + " of " + shortlistPlayerIds.size() + " found in loaded snapshot"
                    + (loaded < shortlistPlayerIds.size() ? " | Missing players are not in the loaded snapshot" : ""));
        } else if (!activeFilter.isEmpty()) {
            status.setText("Filtered players " + players.countPlayers(activeFilter)
                    + " | Total players " + players.countPlayers());
        }
    }

    private void openShortlistCreationDialog() {
        int maxPlayers = FmfShortlistFile.MAX_EXPORT_PLAYERS;
        List<PlayerEntity> visiblePlayers = playersGrid.getDataProvider().fetch(new Query<>(
                0, maxPlayers + 1, playersGrid.getDataCommunicator().getBackEndSorting(), null, null)).toList();
        if (visiblePlayers.size() > maxPlayers) {
            Notification.show("A shortlist can contain up to " + maxPlayers
                    + " players. Narrow the Players view before exporting.", 6000, Notification.Position.TOP_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_WARNING);
            return;
        }
        if (visiblePlayers.isEmpty()) {
            Notification.show("There are no players to export in the current view.", 4000, Notification.Position.TOP_CENTER);
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Create shortlist");
        TextField name = new TextField("Shortlist name");
        name.setRequiredIndicatorVisible(true);
        dialog.add(new VerticalLayout(new Span(visiblePlayers.size() + " players from the current view"), name));

        Button create = new Button("Create", event -> {
            if (name.getValue().isBlank()) {
                name.setErrorMessage("Enter a shortlist name.");
                name.setInvalid(true);
                return;
            }
            try {
                var shortlist = shortlistFiles.createFromPlayers(name.getValue(), visiblePlayers);
                dialog.close();
                Notification.show("Shortlist saved to " + shortlist.path(), 6000, Notification.Position.TOP_CENTER);
            } catch (IllegalArgumentException | IllegalStateException exception) {
                Notification.show(exception.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        create.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button("Cancel", event -> dialog.close()), create);
        dialog.open();
    }

    private void openShortlistUploadDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Upload shortlist");
        dialog.setWidth("480px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        com.vaadin.flow.server.streams.UploadHandler handler = event -> {
            try (var input = event.getInputStream()) {
                var shortlist = shortlistFiles.read(input);
                event.getUI().access(() -> {
                    if (dialog.isOpened()) {
                        applyShortlist(shortlist);
                        dialog.close();
                    }
                });
            } catch (IOException | IllegalArgumentException exception) {
                event.reject("Could not read shortlist");
                event.getUI().access(() -> Notification.show("Could not read shortlist: "
                        + exception.getMessage(), 6000, Notification.Position.TOP_CENTER));
            }
        };
        var upload = new com.vaadin.flow.component.upload.Upload(handler);
        upload.setAcceptedFileExtensions(".fmf");
        upload.setMaxFiles(1);
        upload.setMaxFileSize(ShortlistFileService.MAX_UPLOAD_BYTES);
        upload.addFileRejectedListener(event -> Notification.show(event.getErrorMessage()));
        dialog.add(new Span("Upload an FM27 .fmf shortlist to show its players from the loaded snapshot. Player filters will be reset."), upload);
        dialog.getFooter().add(new Button("Cancel", event -> dialog.close()));
        dialog.open();
    }

    private void applyShortlist(FmfShortlistFile.Shortlist shortlist) {
        shortlistPlayerIds = shortlist.playerUniqueIds().stream().distinct().toList();
        shortlistName = shortlist.name();
        playerFilter = PlayerFilterCriteria.empty();
        if (tabs.getSelectedTab() == playersTab) {
            clearShortlistButton.setVisible(true);
            showPlayers();
        }
    }

    private void showStaff() {
        List<StaffColumn> columns = new ArrayList<>();
        columns.add(new StaffColumn("NAME", "Name", StaffEntity::getName));
        columns.add(new StaffColumn("JOB", "Job", StaffEntity::getJob));
        columns.add(new StaffColumn("BEST_COACHING_ROLE", "Best Coaching Role", MainView::bestStaffRoleLabel));
        columns.add(new StaffColumn("BEST_COACHING_STARS", "Best Stars", MainView::bestStaffRoleStars));
        columns.add(new StaffColumn("CLUB", "Club", StaffEntity::getClub));
        columns.add(new StaffColumn("DIVISION", "Division", StaffEntity::getDivision));
        columns.add(new StaffColumn("NATIONALITY", "Nationality", StaffEntity::getNationality));
        columns.add(new StaffColumn("AGE", "Age", StaffEntity::getAge));
        columns.add(new StaffColumn("CA", "Current Ability", StaffEntity::getCa));
        columns.add(new StaffColumn("PA", "Potential Ability", StaffEntity::getPa));
        columns.add(new StaffColumn("SALARY_WEEKLY_RAW", "Salary Weekly", StaffEntity::getSalaryWeeklyRaw));
        columns.add(new StaffColumn("CONTRACT_END_DATE", "Contract End Date", StaffEntity::getContractEndDate));
        columns.add(new StaffColumn("WORLD_REPUTATION", "World Reputation", StaffEntity::getWorldReputation));
        StaffFilterCriteria activeFilter = staffFilter;
        setStaffGrid(columns, activeFilter);
        setFilterActive(!staffFilter.isEmpty());
        if (!staffFilter.isEmpty()) {
            status.setText("Filtered staff " + staff.countStaff(activeFilter)
                    + " | Total staff " + staff.countStaff());
        }
    }

    private void showClubs() {
        List<GridColumn> columns = List.of(
                new GridColumn("NAME", "Name"),
                new GridColumn("UNIQUE_ID", "Unique ID"),
                new GridColumn("COMPETITION", "Competition"),
                new GridColumn("NATION", "Nation"),
                new GridColumn("REPUTATION", "Reputation"),
                new GridColumn("TRAINING_FACILITIES", "Training Facilities"),
                new GridColumn("YOUTH_FACILITIES", "Youth Facilities"),
                new GridColumn("YOUTH_COACHING", "Youth Coaching"),
                new GridColumn("YOUTH_RECRUITMENT", "Youth Recruitment"),
                new GridColumn("CORPORATE_FACILITIES", "Corporate Facilities"),
                new GridColumn("BALANCE", "Balance"),
                new GridColumn("TRANSFER_BUDGET", "Transfer Budget"),
                new GridColumn("PAYROLL_BUDGET", "Payroll Budget"),
                new GridColumn("CURRENT_WAGES_INCLUDING_BONUSES", "Current wages incl. bonuses (per week)"));
        ClubFilterCriteria activeFilter = clubFilter;
        setClubGrid(columns, activeFilter);
        setFilterActive(!clubFilter.isEmpty());
        if (!clubFilter.isEmpty()) {
            status.setText("Filtered clubs " + clubs.countClubs(activeFilter)
                    + " | Total clubs " + clubs.countClubs());
        }
    }

    private void showCompetitions() {
        List<GridColumn> columns = List.of(
                new GridColumn("NAME", "Name"),
                new GridColumn("NATION", "Nation"),
                new GridColumn("REPUTATION", "Reputation"),
                new GridColumn("GENDER", "Gender"));
        CompetitionFilterCriteria activeFilter = competitionFilter;
        setCompetitionGrid(columns, activeFilter);
        setFilterActive(!competitionFilter.isEmpty());
        if (!competitionFilter.isEmpty()) {
            status.setText("Filtered competitions " + competitions.countCompetitions(activeFilter)
                    + " | Total competitions " + competitions.countCompetitions());
        }
    }

    private void showFixtures() {
        if (fixturesGrid.getColumns().isEmpty()) {
            fixturesGrid.addColumn(FixtureEntity::getKickoffDate)
                    .setKey("KICKOFF_DATE").setHeader("Date").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getKickoffTime)
                    .setKey("KICKOFF_TIME").setHeader("Time").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getOpponent)
                    .setKey("OPPONENT").setHeader("Opponent").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(fixture -> Boolean.TRUE.equals(fixture.getHome()) ? "H" : "A")
                    .setKey("HOME_AWAY").setHeader("H/A").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getCompetition)
                    .setKey("COMPETITION").setHeader("Competition").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getVenue)
                    .setKey("VENUE").setHeader("Venue").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getHomeClub)
                    .setKey("HOME_CLUB").setHeader("Home club").setAutoWidth(true).setResizable(true).setSortable(true);
            fixturesGrid.addColumn(FixtureEntity::getAwayClub)
                    .setKey("AWAY_CLUB").setHeader("Away club").setAutoWidth(true).setResizable(true).setSortable(true);
        }
        refreshFixturesManagers();
        updateFixtureRows();
        setFilterActive(false);
        content.removeAll();
        content.setSizeFull();
        VerticalLayout layout = new VerticalLayout(fixturesManagerSelect, fixturesGrid);
        layout.setPadding(false);
        layout.setSizeFull();
        layout.expand(fixturesGrid);
        content.add(layout);
        content.addClassName("data-workspace");
    }

    private void refreshFixturesManagers() {
        var managers = managedClubContexts.managers();
        var selected = managers.stream().filter(manager -> Objects.equals(manager.managerUniqueId(), fixturesManagerId))
                .findFirst().orElseGet(() -> managers.stream().filter(com.github.fmaiassistent.managedclub.ManagedClubContext::available)
                        .findFirst().orElse(managers.isEmpty() ? null : managers.getFirst()));
        refreshingFixturesManagers = true;
        try {
            fixturesManagerSelect.setItems(managers);
            fixturesManagerSelect.setValue(selected);
            fixturesManagerSelect.setEnabled(managers.size() > 1);
            fixturesManagerId = selected == null ? null : selected.managerUniqueId();
        } finally {
            refreshingFixturesManagers = false;
        }
    }

    private void updateFixtureRows() {
        LocalDate gameDate = snapshotGameDate();
        var managed = fixturesManagerSelect.getValue();
        List<FixtureEntity> upcoming = fixtures.findAllByOrderByKickoffDateAscKickoffTimeAsc().stream()
                .filter(fixture -> managed != null && fixture.isForManagedClub(managed.clubAddress(), managed.clubName()))
                .filter(fixture -> isUpcoming(fixture, gameDate))
                .toList();
        fixturesGrid.setItems(upcoming);
        status.setText("Upcoming fixtures " + upcoming.size());
    }

    private LocalDate snapshotGameDate() {
        Map<String, Object> snapshot = snapshots.reference();
        return parseDate(snapshot == null ? null : Objects.toString(snapshot.get("game_date"), ""));
    }

    private static boolean isUpcoming(FixtureEntity fixture, LocalDate gameDate) {
        LocalDate kickoff = parseDate(fixture.getKickoffDate());
        return gameDate == null || kickoff == null || !kickoff.isBefore(gameDate);
    }

    private static LocalDate parseDate(String value) {
        try {
            return value == null || value.isBlank() ? null : LocalDate.parse(value);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private void openOpponentDetailsDialog(FixtureEntity fixture) {
        String opponentName = display(fixture.getOpponent());
        ClubEntity opponent = fixture.getOpponentClubEntity();
        if (opponent == null) {
            opponent = clubs.findAllClubs().stream()
                    .filter(club -> equalsText(club.getName(), fixture.getOpponent()))
                    .max(Comparator.comparingInt(club -> value(club.getReputation())))
                    .orElse(null);
        }

        List<PlayerEntity> squad = players.findAllPlayerEntities().stream()
                .filter(player -> equalsText(player.getPlayingClub(), fixture.getOpponent())
                        || (blank(player.getPlayingClub()) && equalsText(player.getClub(), fixture.getOpponent())))
                .sorted(Comparator.comparingInt((PlayerEntity player) -> value(player.getCa())).reversed()
                        .thenComparing(player -> Objects.toString(player.getName(), "")))
                .toList();

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(opponentName + " — opposition report");
        dialog.setWidth("1100px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("opponent-detail-dialog");

        Component playersView = opponentPlayersView(squad);
        Component clubView = opponentClubView(opponent, fixture.getOpponent());
        Component reportView = opponentReportView(squad);
        Tab squadTab = new Tab("Players");
        Tab clubTab = new Tab("Club");
        Tab reportTab = new Tab("Report");
        Tabs detailTabs = new Tabs(squadTab, clubTab, reportTab);
        detailTabs.addClassName("dialog-tabs");
        Div detailContent = new Div(playersView);
        detailContent.setWidthFull();
        detailContent.addClassName("dialog-content");
        detailTabs.addSelectedChangeListener(event -> {
            detailContent.removeAll();
            detailContent.add(event.getSelectedTab() == squadTab ? playersView
                    : event.getSelectedTab() == clubTab ? clubView : reportView);
        });

        Button close = new Button("Close", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());
        close.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.add(detailTabs, detailContent);
        dialog.getFooter().add(close);
        dialog.open();
    }

    private Component opponentPlayersView(List<PlayerEntity> squad) {
        if (squad.isEmpty()) return emptyDialogMessage("No players are loaded for this opponent.");
        Grid<PlayerEntity> grid = new Grid<>();
        configureGrid(grid);
        grid.setHeight("min(52vh, 520px)");
        grid.addColumn(PlayerEntity::getName).setHeader("Name").setAutoWidth(true).setFlexGrow(1).setSortable(true);
        grid.addColumn(PositionTextFormatter::format).setHeader("Position").setAutoWidth(true).setSortable(true);
        grid.addColumn(PlayerEntity::getCa).setHeader("Current Ability").setAutoWidth(true).setSortable(true);
        grid.addColumn(PlayerEntity::getPa).setHeader("Potential Ability").setAutoWidth(true).setSortable(true);
        grid.setItems(squad);
        grid.addItemClickListener(event -> openPlayerDetailsDialog(event.getItem()));
        return grid;
    }

    private Component opponentClubView(ClubEntity club, String fallbackName) {
        if (club == null) return emptyDialogMessage("No club information is loaded for " + display(fallbackName) + ".");
        var details=detailLayout(List.of(
                new DetailField("Name", club.getName()), new DetailField("Competition", club.getCompetition()),
                new DetailField("Nation", club.getNation()), new DetailField("Reputation", club.getReputation()),
                new DetailField("Training Facilities", club.getTrainingFacilities()),
                new DetailField("Youth Facilities", club.getYouthFacilities()),
                new DetailField("Youth Coaching", club.getYouthCoaching()),
                new DetailField("Youth Recruitment", club.getYouthRecruitment()),
                new DetailField("Corporate Facilities", club.getCorporateFacilities())));
        var finances = new VerticalLayout(detailLayout(List.of(
                new DetailField("Balance", moneyDisplay(club.getBalance())),
                new DetailField("Transfer Budget", moneyDisplay(club.getTransferBudget())),
                new DetailField("Payroll Budget (per week)", moneyDisplay(club.getPayrollBudget())),
                new DetailField("Current wages incl. bonuses (per week)",moneyDisplay(club.getCurrentWagesIncludingBonuses())))));
        finances.setPadding(false);
        var coefficient=clubs.findClubCoefficients(club.getUniqueId());
        var loans=clubs.findClubFinancialLoans(club.getUniqueId());
        var ledger=clubs.findClubFinancialLedger(club.getUniqueId());
        var competitionIncome=clubs.findClubCompetitionIncome(club.getUniqueId());
        var history=clubs.findClubFinancialHistory(club.getUniqueId());
        loans.ifPresent(l->finances.add(new ClubFinancialLoansPanel(l)));
        ledger.ifPresent(l->finances.add(new ClubFinancialLedgerPanel(l)));
        competitionIncome.ifPresent(p->finances.add(new ClubFinancialCompetitionsPanel(p.profile(),p.names())));
        history.ifPresent(p->finances.add(new ClubFinancialHistoryPanel(p)));
        Component coefficients = coefficient.<Component>map(c -> new ClubCoefficientsPanel(c.coefficients()))
                .orElseGet(() -> emptyDialogMessage("No coefficients are loaded for this club."));
        Tab overviewTab = new Tab("Overview");
        Tab financesTab = new Tab("Finances");
        Tab coefficientsTab = new Tab("Coefficients");
        Tabs clubTabs = new Tabs(overviewTab, financesTab, coefficientsTab);
        clubTabs.addClassName("dialog-tabs");
        Div clubContent = new Div(details);
        clubContent.setWidthFull();
        clubContent.addClassName("dialog-content");
        clubTabs.addSelectedChangeListener(event -> {
            clubContent.removeAll();
            clubContent.add(event.getSelectedTab() == financesTab ? finances
                    : event.getSelectedTab() == coefficientsTab ? coefficients : details);
        });
        var layout = new VerticalLayout(clubTabs, clubContent);
        layout.addClassName("club-details");
        layout.setPadding(false);
        layout.setSpacing(false);
        layout.setWidthFull();
        return layout;
    }

    private void showClubCoefficients() {
        var grid=new Grid<ClubDatabaseService.CoefficientClub>();configureGrid(grid);
        var search=new TextField("Club name");search.setPlaceholder("Search club coefficients");search.setMaxLength(128);
        search.setClearButtonVisible(true);search.setValueChangeMode(com.vaadin.flow.data.value.ValueChangeMode.LAZY);
        grid.addColumn(ClubDatabaseService.CoefficientClub::uniqueId).setHeader("Unique ID");
        grid.addColumn(ClubDatabaseService.CoefficientClub::name).setHeader("Club").setAutoWidth(true);
        grid.addColumn(c->ClubCoefficientsPanel.number(c.coefficients().fiveYearCoefficient())).setHeader("Five-year coefficient");
        grid.addColumn(c->c.coefficients().fiveYearRank()).setHeader("Five-year ranking");
        grid.addColumn(c->ClubCoefficientsPanel.number(c.coefficients().tenYearCoefficient())).setHeader("Ten-year coefficient");
        grid.addColumn(c->c.coefficients().tenYearRank()).setHeader("Ten-year ranking");
        grid.addColumn(c->ClubCoefficientsPanel.number(c.coefficients().currentSeasonPoints())).setHeader("Current-season points");
        grid.setDataProvider(DataProvider.fromCallbacks(q->clubs.findCoefficientClubs(search.getValue(),
                PageRequest.of(q.getPage(),q.getPageSize(),Sort.by("name").ascending().and(Sort.by("uniqueId")))).stream(),
                q->boundedCount(clubs.countCoefficientClubs(search.getValue()))));
        search.addValueChangeListener(e->grid.getDataProvider().refreshAll());
        grid.addItemClickListener(e->{
            var club=e.getItem();var dialog=new Dialog();dialog.setHeaderTitle(display(club.name()));
            dialog.add(new ClubCoefficientsPanel(club.coefficients()));
            dialog.getFooter().add(new Button("Close",click->dialog.close()));dialog.open();
        });
        var layout=new VerticalLayout(search,grid);layout.setPadding(false);layout.setSizeFull();layout.expand(grid);
        content.removeAll();content.setSizeFull();content.add(layout);
    }

    private Component opponentReportView(List<PlayerEntity> squad) {
        if (squad.isEmpty()) return emptyDialogMessage("A strengths and weaknesses report needs loaded opponent players.");
        List<PlayerEntity> firstTeam = squad.stream().limit(18).toList();
        List<OppositionProfile> profiles = oppositionProfiles(firstTeam);
        List<DetailField> fields = new ArrayList<>();
        double averageCa = firstTeam.stream().map(PlayerEntity::getCa).filter(Objects::nonNull)
                .mapToInt(Integer::intValue).average().orElse(0);
        fields.add(new DetailField("First-team average CA", round1(averageCa)));
        profiles.stream().sorted(Comparator.comparingDouble(OppositionProfile::rating).reversed()).limit(3)
                .forEach(profile -> fields.add(new DetailField("Strength — " + profile.label(), profile.rating() + " / 20")));
        profiles.stream().sorted(Comparator.comparingDouble(OppositionProfile::rating)).limit(3)
                .forEach(profile -> fields.add(new DetailField("Weakness — " + profile.label(), profile.rating() + " / 20")));
        Span note = new Span("Based on the best " + firstTeam.size()
                + " loaded players by current ability. Fitness reflects the loaded snapshot; unknown values are not loaded. Opponent tactics, form, morale, suspensions and rotation are not loaded.");
        note.addClassName("report-note");
        VerticalLayout layout = new VerticalLayout(detailLayout(fields), note);
        layout.setPadding(false);
        return layout;
    }

    static List<OppositionProfile> oppositionProfiles(List<PlayerEntity> squad) {
        return List.of(
                oppositionProfile("Attacking", squad, List.of(PlayerEntity::getFinishing, PlayerEntity::getOffTheBall, PlayerEntity::getDribbling, PlayerEntity::getFirstTouch, PlayerEntity::getComposure)),
                oppositionProfile("Chance creation", squad, List.of(PlayerEntity::getPassing, PlayerEntity::getVision, PlayerEntity::getTechnique, PlayerEntity::getDecisions, PlayerEntity::getFlair)),
                oppositionProfile("Defending", squad, List.of(PlayerEntity::getMarking, PlayerEntity::getTackling, PlayerEntity::getPositioning, PlayerEntity::getConcentration, PlayerEntity::getAnticipation)),
                oppositionProfile("Aerial", squad, List.of(PlayerEntity::getHeading, PlayerEntity::getJumpingReach, PlayerEntity::getStrength, PlayerEntity::getBravery)),
                oppositionProfile("Pace and mobility", squad, List.of(PlayerEntity::getPace, PlayerEntity::getAcceleration, PlayerEntity::getAgility, PlayerEntity::getStamina)),
                oppositionProfile("Work and mentality", squad, List.of(PlayerEntity::getWorkRate, PlayerEntity::getTeamwork, PlayerEntity::getDetermination, PlayerEntity::getLeadership, PlayerEntity::getPressure)));
    }

    private static OppositionProfile oppositionProfile(String label, List<PlayerEntity> squad, List<Function<PlayerEntity, Integer>> attributes) {
        double average = squad.stream().flatMapToInt(player -> attributes.stream().mapToInt(attribute -> value(attribute.apply(player))))
                .filter(attribute -> attribute > 0).average().orElse(0);
        return new OppositionProfile(label, round1(average));
    }

    private static Component emptyDialogMessage(String message) {
        Span empty = new Span(message);
        empty.addClassName("dialog-empty-state");
        return empty;
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static boolean equalsText(String left, String right) { return left != null && right != null && left.equalsIgnoreCase(right); }
    private static int value(Integer value) { return value == null ? 0 : value; }
    private static double round1(double value) { return Math.round(value * 10.0) / 10.0; }

    private void showRecruitment() {
        if (recruitmentGrid.getColumns().isEmpty()) {
            recruitmentGrid.addColumn(item -> display(item.get("name")))
                    .setKey("NAME").setHeader("Player").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("name")));
            recruitmentGrid.addColumn(item -> display(item.get("club")))
                    .setKey("CLUB").setHeader("Club").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("club")));
            recruitmentGrid.addColumn(item -> display(item.get("interest_status")))
                    .setKey("INTEREST").setHeader("Interest").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("interest_status")));
            recruitmentGrid.addColumn(item -> display(item.get("deal_stage")))
                    .setKey("STAGE").setHeader("Stage").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("deal_stage")));
            recruitmentGrid.addColumn(item -> display(item.get("source")))
                    .setKey("SOURCE").setHeader("Source").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("source")));
            recruitmentGrid.addColumn(item -> display(item.get("observed_game_date")))
                    .setKey("OBSERVED").setHeader("Observed").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("observed_game_date")));
            recruitmentGrid.addColumn(item -> display(item.get("valid_until_game_date")))
                    .setKey("VALID_UNTIL").setHeader("Valid until").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> display(item.get("valid_until_game_date")));
            recruitmentGrid.addColumn(item -> Boolean.TRUE.equals(item.get("effective")) ? "Active" : "Expired")
                    .setKey("STATUS").setHeader("Status").setAutoWidth(true).setResizable(true)
                    .setTooltipGenerator(item -> Boolean.TRUE.equals(item.get("effective")) ? "Active" : "Expired");
            recruitmentGrid.addComponentColumn(item -> {
                Button delete = new Button("Delete", VaadinIcon.TRASH.create());
                delete.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_ERROR);
                delete.addClickListener(ignored -> deleteRecruitmentCase(item));
                return delete;
            }).setKey("DELETE").setHeader("").setWidth("110px").setFlexGrow(0);
        }
        List<Map<String, Object>> rows = recruitment.board();
        recruitmentGrid.setItems(rows);
        long active = rows.stream().filter(row -> Boolean.TRUE.equals(row.get("effective"))).count();
        Span summary = new Span("Recruitment evidence: " + active + " active, "
                + (rows.size() - active) + " expired");
        summary.addClassName("app-status");
        Button clearExpired = new Button("Clear expired", VaadinIcon.TRASH.create(), ignored -> {
            int removed = recruitment.deleteExpired();
            Notification.show(removed == 0
                            ? "No expired recruitment evidence to clear."
                            : "Cleared " + removed + " expired recruitment " + (removed == 1 ? "case." : "cases."),
                    3000, Notification.Position.TOP_CENTER);
            showRecruitment();
        });
        clearExpired.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        HorizontalLayout toolbar = new HorizontalLayout(summary, clearExpired);
        toolbar.setAlignItems(HorizontalLayout.Alignment.CENTER);
        toolbar.expand(summary);
        toolbar.setWidthFull();
        VerticalLayout view = new VerticalLayout(toolbar, recruitmentGrid);
        view.setSizeFull();
        view.setPadding(false);
        view.setSpacing(false);
        view.expand(recruitmentGrid);
        content.removeAll();
        content.setSizeFull();
        content.add(view);
        content.addClassName("data-workspace");
    }

    private void deleteRecruitmentCase(Map<String, Object> item) {
        Object uid = item.get("player_unique_id");
        Long uniqueId = uid instanceof Number number ? number.longValue() : null;
        String careerKey = Objects.toString(item.get("career_key"), null);
        if (uniqueId == null || !recruitment.delete(careerKey, uniqueId)) {
            Notification.show("Recruitment evidence is already gone.", 2500, Notification.Position.TOP_CENTER);
        } else {
            Notification.show("Recruitment evidence removed.", 2500, Notification.Position.TOP_CENTER);
        }
        showRecruitment();
    }

    private void setClubGrid(List<GridColumn> columns, ClubFilterCriteria filter) {
        if (clubsGrid.getColumns().isEmpty()) {
            for (GridColumn column : columns) {
                clubsGrid.addColumn(club -> displayColumn(column.key(), clubColumnValue(club, column.key())))
                        .setKey(column.key())
                        .setHeader(column.header())
                        .setAutoWidth(true)
                        .setResizable(true)
                        .setSortProperty(column.key())
                        .setSortable(true)
                        .setTooltipGenerator(club -> displayColumn(column.key(), clubColumnValue(club, column.key())));
            }
        }
        clubsGrid.setDataProvider(DataProvider.fromCallbacks(
                query -> clubs.findClubPage(filter, pageable(query.getPage(), query.getPageSize(),
                        query.getSortOrders(), MainView::catalogSortProperty)).stream(),
                query -> boundedCount(clubs.countClubs(filter))));
        content.removeAll();
        content.setSizeFull();
        content.add(clubsGrid);
        content.addClassName("data-workspace");
    }

    private void setStaffGrid(List<StaffColumn> columns, StaffFilterCriteria filter) {
        if (staffGrid.getColumns().isEmpty()) {
            for (StaffColumn column : columns) {
                Grid.Column<StaffEntity> gridColumn = staffGrid.addColumn(
                                value -> displayColumn(column.key(), column.value(value)))
                        .setKey(column.key()).setHeader(column.header()).setAutoWidth(true).setResizable(true);
                gridColumn.setTooltipGenerator(staff -> displayColumn(column.key(), column.value(staff)));
                String sortProperty = staffSortProperty(column.key());
                if (sortProperty != null) {
                    gridColumn.setSortProperty(column.key()).setSortable(true);
                }
            }
        }
        staffGrid.setDataProvider(DataProvider.fromCallbacks(
                query -> staff.findStaffPage(filter, pageable(query.getPage(), query.getPageSize(),
                        query.getSortOrders(), MainView::staffSortProperty)).stream(),
                query -> boundedCount(staff.countStaff(filter))));
        content.removeAll();
        content.setSizeFull();
        content.add(staffGrid);
        content.addClassName("data-workspace");
    }

    private void setCompetitionGrid(List<GridColumn> columns, CompetitionFilterCriteria filter) {
        if (competitionsGrid.getColumns().isEmpty()) {
            for (GridColumn column : columns) {
                competitionsGrid.addColumn(competition -> displayColumn(column.key(), competitionColumnValue(competition, column.key())))
                        .setKey(column.key())
                        .setHeader(column.header())
                        .setAutoWidth(true)
                        .setResizable(true)
                        .setSortProperty(column.key())
                        .setSortable(true)
                        .setTooltipGenerator(competition -> displayColumn(column.key(), competitionColumnValue(competition, column.key())));
            }
        }
        competitionsGrid.setDataProvider(DataProvider.fromCallbacks(
                query -> competitions.findCompetitionPage(filter, pageable(query.getPage(), query.getPageSize(),
                        query.getSortOrders(), MainView::catalogSortProperty)).stream(),
                query -> boundedCount(competitions.countCompetitions(filter))));
        content.removeAll();
        content.setSizeFull();
        content.add(competitionsGrid);
        content.addClassName("data-workspace");
    }

    private void setPlayerGrid(List<PlayerColumn> columns, PlayerFilterCriteria filter) {
        playersGrid.setPartNameGenerator(this::playerRowPartName);
        if (playersGrid.getColumns().isEmpty()) {
            for (PlayerColumn column : columns) {
                Grid.Column<PlayerEntity> gridColumn = playersGrid.addColumn(
                                player -> displayColumn(column.key(), column.value(player)))
                        .setKey(column.key())
                        .setHeader(column.header())
                        .setAutoWidth(true)
                        .setResizable(true);
                gridColumn.setTooltipGenerator(player -> displayColumn(column.key(), column.value(player)));
                String sortProperty = playerSortProperty(column.key());
                if (sortProperty != null) {
                    gridColumn.setSortProperty(column.key()).setSortable(true);
                }
            }
        }
        List<Long> capturedShortlist = shortlistPlayerIds;
        playersGrid.setDataProvider(DataProvider.fromCallbacks(
                query -> players.findPlayerPage(filter, capturedShortlist, pageable(query.getPage(), query.getPageSize(),
                        query.getSortOrders(), MainView::playerSortProperty)).stream(),
                query -> boundedCount(players.countPlayers(filter, capturedShortlist))));
        content.removeAll();
        content.setSizeFull();
        content.add(playersGrid);
        content.addClassName("data-workspace");
    }

    private static Pageable pageable(
            int page,
            int pageSize,
            List<QuerySortOrder> orders,
            Function<String, String> propertyMapper) {
        List<Sort.Order> mapped = orders.stream()
                .map(order -> {
                    String property = propertyMapper.apply(order.getSorted());
                    if (property == null) {
                        return null;
                    }
                    return new Sort.Order(
                            order.getDirection() == SortDirection.ASCENDING
                                    ? Sort.Direction.ASC : Sort.Direction.DESC,
                            property);
                })
                .filter(Objects::nonNull)
                .toList();
        Sort sort = mapped.isEmpty() ? Sort.by("name").ascending() : Sort.by(mapped);
        return PageRequest.of(Math.max(0, page), Math.max(1, pageSize), sort);
    }

    private static String playerSortProperty(String key) {
        return switch (key) {
            case "POSITION" -> null;
            default -> PlayerColumnNames.toEntityFieldName(key.toLowerCase(Locale.ROOT));
        };
    }

    private static String staffSortProperty(String key) {
        return switch (key) {
            case "BEST_COACHING_ROLE", "BEST_COACHING_STARS" -> null;
            default -> PlayerColumnNames.toEntityFieldName(key.toLowerCase(Locale.ROOT));
        };
    }

    private static String catalogSortProperty(String key) {
        return PlayerColumnNames.toEntityFieldName(key.toLowerCase(Locale.ROOT));
    }

    private static int boundedCount(long count) {
        return count > Integer.MAX_VALUE ? Integer.MAX_VALUE : Math.toIntExact(Math.max(0, count));
    }

    private String playerRowPartName(PlayerEntity player) {
        String filterClub = playerFilter.club();
        if (filterClub == null || filterClub.isBlank()) {
            return null;
        }
        boolean contractedToFilter = sameText(player.getClub(), filterClub);
        boolean playingAtFilter = sameText(player.getPlayingClub(), filterClub);
        if (contractedToFilter && !playingAtFilter) {
            return "contract-club-loaned-out";
        }
        if (playingAtFilter && !contractedToFilter) {
            return "playing-club-loaned-in";
        }
        return null;
    }

    private void configureLoadingDialog() {
        spinner.setIndeterminate(true);
        spinner.addClassName("loading-progress");
        loadingDialog.setModality(ModalityMode.STRICT);
        loadingDialog.setCloseOnEsc(false);
        loadingDialog.setCloseOnOutsideClick(false);
        loadingDialog.setDraggable(false);
        loadingDialog.setResizable(false);

        VerticalLayout content = new VerticalLayout(
                new Div(VaadinIcon.DATABASE.create()),
                spinner,
                new Span("Reading Football Manager memory"),
                loadingPhase,
                new Span("Players, staff, clubs and competitions will refresh automatically.")
        );
        content.setAlignItems(FlexComponent.Alignment.CENTER);
        content.setPadding(true);
        content.addClassName("loading-content");

        loadingDialog.add(content);
        loadingDialog.addClassName("loading-dialog");
    }

    private void openPlayerDetailsDialog(PlayerEntity player) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(display(player.getName()));
        dialog.setWidth("1100px");
        dialog.setHeight("min(850px, calc(100dvh - 32px))");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("player-detail-dialog");

        List<DetailField> infoFields = playerInfoFields(player);
        infoFields.addAll(playerDutyFields(player));
        VerticalLayout info = new VerticalLayout(detailLayout(infoFields));
        info.setPadding(false);
        info.addClassName("detail-info");
        if (Boolean.TRUE.equals(player.getOnDuty())) {
            Span dutyWarning = new Span(dutySummary(player));
            dutyWarning.addClassName("duty-warning");
            info.addComponentAsFirst(dutyWarning);
        }
        if (Boolean.TRUE.equals(player.getInjured())) {
            Span injuryWarning = new Span(injurySummary(player));
            injuryWarning.addClassName("injury-warning");
            info.addComponentAsFirst(injuryWarning);
        }

        Checkbox showGoalkeeping = new Checkbox("Show goalkeeping attributes");
        showGoalkeeping.setValue(isGoalkeeper(player));
        ComboBox<String> inPossessionRole = roleComboBox("In possession role", PlayerRoleAttributeCatalog.IN_POSSESSION);
        ComboBox<String> outOfPossessionRole = roleComboBox("Out of possession role", PlayerRoleAttributeCatalog.OUT_OF_POSSESSION);
        Div attributes = new Div();
        attributes.setWidthFull();
        attributes.addClassName("attribute-panel");
        renderAttributeColumns(attributes, player, showGoalkeeping.getValue(), Map.of());
        showGoalkeeping.addValueChangeListener(event -> renderAttributeColumns(
                attributes,
                player,
                event.getValue(),
                selectedRolePriorities(inPossessionRole, outOfPossessionRole)));
        inPossessionRole.addValueChangeListener(event -> {
            if (event.getValue() != null && !event.getValue().isBlank()) {
                outOfPossessionRole.clear();
            }
            renderAttributeColumns(attributes, player, showGoalkeeping.getValue(), selectedRolePriorities(inPossessionRole, outOfPossessionRole));
        });
        outOfPossessionRole.addValueChangeListener(event -> {
            if (event.getValue() != null && !event.getValue().isBlank()) {
                inPossessionRole.clear();
            }
            renderAttributeColumns(attributes, player, showGoalkeeping.getValue(), selectedRolePriorities(inPossessionRole, outOfPossessionRole));
        });
        HorizontalLayout attributeToolbar = new HorizontalLayout(showGoalkeeping, inPossessionRole, outOfPossessionRole);
        attributeToolbar.setWidthFull();
        attributeToolbar.setAlignItems(Alignment.END);
        attributeToolbar.expand(showGoalkeeping);
        attributeToolbar.addClassName("attribute-toolbar");
        VerticalLayout attributesView = new VerticalLayout(attributeToolbar, attributes);
        attributesView.setPadding(false);
        attributesView.setSpacing(true);
        attributesView.addClassName("attributes-view");

        Div positions = positionField(player);

        Tab infoTab = new Tab("Info");
        Tab attributesTab = new Tab("Attributes");
        Tab positionsTab = new Tab("Positions");
        Tab contractsTab = new Tab("Contracts");
        Tabs detailTabs = new Tabs(infoTab, attributesTab, positionsTab, contractsTab);
        Tab managementTab = new Tab("Management profile");
        if (NonPlayingProfilePanel.hasData(player.getNonPlayingProfileHex(), player.getNonPlayingProfileSha256()))
            detailTabs.add(managementTab);
        detailTabs.addClassName("dialog-tabs");
        Div detailContent = new Div(info);
        detailContent.setWidthFull();
        detailContent.addClassName("dialog-content");
        detailTabs.addSelectedChangeListener(event -> {
            detailContent.removeAll();
            if (event.getSelectedTab() == infoTab) {
                detailContent.add(info);
            } else if (event.getSelectedTab() == attributesTab) {
                detailContent.add(attributesView);
            } else if (event.getSelectedTab() == contractsTab) {
                detailContent.add(new ContractDetailsPanel(contracts.findPlayerContracts(player.getId(), player.getUniqueId()), this::moneyDisplay, this::salaryWeeklyDisplay, true));
            } else if (event.getSelectedTab() == managementTab) {
                detailContent.add(new NonPlayingProfilePanel(player.getNonPlayingProfileHex(), player.getNonPlayingProfileSha256()));
            } else {
                detailContent.add(positions);
            }
        });

        Button close = new Button("Close", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());
        close.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.add(profileHeader(player.getName(), PositionTextFormatter.format(player),
                List.of(new DetailField("Club", player.getClub()),
                        new DetailField("Age", player.getAge()),
                        new DetailField("Current ability", player.getCa()),
                        new DetailField("Potential ability", player.getPa()))), detailTabs, detailContent);
        Button scoutPlayer = new Button("Scout this player", VaadinIcon.SEARCH.create());
        scoutPlayer.setEnabled(player.getUniqueId() != null && player.getUniqueId() > 0
                && scouting.isSupported() && !scouting.isRunning());
        scoutPlayer.addClickListener(event -> startScouting(() -> scouting.scoutPlayer(player.getUniqueId())));
        dialog.getFooter().add(scoutPlayer, close);
        dialog.open();
    }

    private List<DetailField> playerDutyFields(PlayerEntity player) {
        if (!Boolean.TRUE.equals(player.getOnDuty())) {
            return List.of();
        }
        return List.of(
                new DetailField("On International Duty", "Yes"),
                new DetailField("Duty Since", display(player.getDutyStartDate())),
                new DetailField("Duty Until", display(player.getDutyEndDate())));
    }

    private String dutySummary(PlayerEntity player) {
        StringBuilder summary = new StringBuilder("On international duty");
        if (player.getDutyEndDate() != null && !player.getDutyEndDate().isBlank()) {
            summary.append(" until ").append(player.getDutyEndDate());
        }
        if (player.getDutyStartDate() != null && !player.getDutyStartDate().isBlank()) {
            summary.append(" (since ").append(player.getDutyStartDate()).append(")");
        }
        return summary.toString();
    }

    List<DetailField> playerInfoFields(PlayerEntity player) {
        List<DetailField> fields = new ArrayList<>(List.of(
                new DetailField("Name", player.getName()),
                new DetailField("Age", player.getAge()),
                new DetailField("Height", heightDisplay(player)),
                new DetailField("Nationality", player.getNationality()),
                new DetailField("Club", player.getClub()),
                new DetailField("Playing Club", player.getPlayingClub()),
                new DetailField("Position", PositionTextFormatter.format(player)),
                new DetailField("Match Load", fitnessDisplay(player.getMatchLoad())),
                new DetailField("Training Load", fitnessDisplay(player.getTrainingLoad())),
                new DetailField("Injury Susceptibility", fitnessDisplay(player.getInjurySusceptibility())),
                new DetailField("Condition", fitnessPercentage(player.getCondition())),
                new DetailField("Sharpness", fitnessPercentage(player.getSharpness())),
                new DetailField("Overall Risk", fitnessDisplay(player.getOverallRisk())),
                new DetailField("Fatigue (raw)", fitnessDisplay(player.getFatigue())),
                new DetailField("Player Traits", player.getPlayerTraits() == null ? "Not loaded"
                        : player.getPlayerTraits().isBlank() ? "None" : player.getPlayerTraits()),
                new DetailField("Salary Weekly", salaryWeeklyDisplay(player.getSalaryWeeklyRaw())),
                new DetailField("Asking Price", moneyDisplay(player.getAskingPrice())),
                new DetailField("Joined Club Date", player.getJoinedClubDate()),
                new DetailField("Contract End Date", player.getContractEndDate()),
                new DetailField("Current Reputation", player.getCurrentReputation()),
                new DetailField("Home Reputation", player.getHomeReputation()),
                new DetailField("World Reputation", player.getWorldReputation())));
        if (Boolean.TRUE.equals(player.getInjured())) {
            fields.add(new DetailField("Injured", "Yes"));
            fields.add(new DetailField("Injury", display(player.getInjury())));
            fields.add(new DetailField("Injury Start Date", display(player.getInjuryStartDate())));
            fields.add(new DetailField("Expected Return", display(player.getInjuryExpectedReturn())));
            fields.add(new DetailField("Full Training In (days)",
                    display(player.getInjuryFullTrainingDaysRemaining())));
            fields.add(new DetailField("Light Training In (days)",
                    display(player.getInjuryLightTrainingDaysRemaining())));
        }
        return fields;
    }

    private static Object fitnessDisplay(Object value) {
        return value == null ? "Unknown" : value;
    }

    private static String fitnessPercentage(Object value) {
        return value instanceof Number number ? String.format(Locale.ROOT, "%.2f%%", number.doubleValue() / 100.0)
                : "Unknown";
    }

    static String injurySummary(PlayerEntity player) {
        String injury = Objects.toString(player.getInjury(), "").trim();
        String expected = Objects.toString(player.getInjuryExpectedReturn(), "").trim();
        StringBuilder summary = new StringBuilder("Injured");
        if (!injury.isEmpty()) {
            summary.append(": ").append(injury);
        }
        if (player.getInjuryFullTrainingDaysRemaining() != null) {
            summary.append(" — full training in ").append(player.getInjuryFullTrainingDaysRemaining()).append(" days");
        }
        if (!expected.isEmpty()) {
            summary.append(" (expected return ").append(expected).append(")");
        }
        return summary.toString();
    }

    private void openStaffDetailsDialog(StaffEntity staffMember) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(display(staffMember.getName()));
        dialog.setWidth("1000px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");

        VerticalLayout info = new VerticalLayout(detailLayout(List.of(
                new DetailField("Staff Unique ID", staffMember.getUniqueId()),
                new DetailField("Job", staffMember.getJob()),
                new DetailField("Club", staffMember.getClub()),
                new DetailField("Division", staffMember.getDivision()),
                new DetailField("Nationality", staffMember.getNationality()),
                new DetailField("Gender", staffMember.getGender()),
                new DetailField("Age", staffMember.getAge()),
                new DetailField("Date of Birth", staffMember.getDateOfBirth()),
                new DetailField("Salary Weekly", salaryWeeklyDisplay(staffMember.getSalaryWeeklyRaw())),
                new DetailField("Contract End Date", staffMember.getContractEndDate()),
                new DetailField("Current Ability", staffMember.getCa()),
                new DetailField("Potential Ability", staffMember.getPa()),
                new DetailField("Current Reputation", staffMember.getCurrentReputation()),
                new DetailField("Home Reputation", staffMember.getHomeReputation()),
                new DetailField("World Reputation", staffMember.getWorldReputation()))));
        info.setPadding(false);

        List<DetailField> attributeDetails = StaffAttributeDefinitions.ALL.stream()
                .map(attribute -> {
                    Object value = staffMember.value(attribute.key());
                    String display = value instanceof Number number
                            ? number.intValue() + " - " + StaffRoleRatingCalculator.quality(number.doubleValue())
                            : "-";
                    return new DetailField(attribute.label(), display);
                })
                .toList();
        VerticalLayout attributes = new VerticalLayout(detailLayout(attributeDetails));
        attributes.setPadding(false);

        Grid<StaffRoleRatingCalculator.RoleRating> roleGrid = new Grid<>();
        roleGrid.addColumn(StaffRoleRatingCalculator.RoleRating::label).setHeader("Training assignment")
                .setWidth("180px").setFlexGrow(0);
        roleGrid.addColumn(value -> starsDisplay(value.stars())).setHeader("Stars")
                .setWidth("75px").setFlexGrow(0);
        roleGrid.addColumn(StaffRoleRatingCalculator.RoleRating::score20).setHeader("Score / 20")
                .setWidth("90px").setFlexGrow(0);
        roleGrid.addColumn(StaffRoleRatingCalculator.RoleRating::quality).setHeader("Quality")
                .setWidth("125px").setFlexGrow(0);
        roleGrid.addComponentColumn(MainView::roleAttributesComponent).setHeader("Role-specific attributes")
                .setWidth("480px").setFlexGrow(1);
        roleGrid.setItems(StaffRoleRatingCalculator.ratings(staffMember));
        roleGrid.setHeight("min(520px, 55vh)");
        roleGrid.addThemeVariants(GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_ROW_STRIPES);
        roleGrid.setWidthFull();

        Tab infoTab = new Tab("Info");
        Tab attributesTab = new Tab("Attributes");
        Tab rolesTab = new Tab("Coaching roles");
        Tab contractsTab = new Tab("Contracts");
        Tabs detailTabs = new Tabs(infoTab, attributesTab, rolesTab, contractsTab);
        Tab managementTab = new Tab("Management profile");
        if (NonPlayingProfilePanel.hasData(staffMember.getNonPlayingProfileHex(), staffMember.getNonPlayingProfileSha256()))
            detailTabs.add(managementTab);
        Div detailContent = new Div(info);
        detailContent.setWidthFull();
        detailTabs.addSelectedChangeListener(event -> {
            detailContent.removeAll();
            if(event.getSelectedTab()==contractsTab) {
                detailContent.add(new ContractDetailsPanel(contracts.findStaffContracts(staffMember.getId(), staffMember.getUniqueId()), this::moneyDisplay, this::salaryWeeklyDisplay, false));
            } else if (event.getSelectedTab()==managementTab) {
                detailContent.add(new NonPlayingProfilePanel(staffMember.getNonPlayingProfileHex(), staffMember.getNonPlayingProfileSha256()));
            } else detailContent.add(event.getSelectedTab() == attributesTab ? attributes
                    : event.getSelectedTab() == rolesTab ? roleGrid : info);
        });
        Button close = new Button("Close", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());
        close.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.add(profileHeader(staffMember.getName(), staffMember.getJob(),
                List.of(new DetailField("Club", staffMember.getClub()),
                        new DetailField("Age", staffMember.getAge()),
                        new DetailField("Nationality", staffMember.getNationality()))), detailTabs, detailContent);
        dialog.getFooter().add(close);
        dialog.open();
    }

    private void openFilterDialog() {
        if (tabs.getSelectedTab() == staffTab) {
            openStaffFilterDialog();
        } else if (tabs.getSelectedTab() == clubsTab) {
            openClubFilterDialog();
        } else if (tabs.getSelectedTab() == competitionsTab) {
            openCompetitionFilterDialog();
        } else {
            openPlayerFilterDialog();
        }
    }

    private void openSettingsDialog() {
        settingsDialog().open();
    }

    Dialog settingsDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Settings");
        dialog.setWidth("420px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("settings-dialog");

        Select<MoneyCurrency> currencySelect = new Select<>();
        currencySelect.setLabel("Currency");
        currencySelect.setItems(MoneyCurrency.POUND, MoneyCurrency.DOLLAR, MoneyCurrency.EURO);
        currencySelect.setItemLabelGenerator(MoneyCurrency::label);
        currencySelect.setValue(currency);

        Select<DesktopMemoryPreset> memorySelect = new Select<>();
        memorySelect.setLabel("Database size");
        memorySelect.setItems(DesktopMemoryPreset.values());
        memorySelect.setItemLabelGenerator(DesktopMemoryPreset::label);
        memorySelect.setPlaceholder("Choose database size");
        memorySelect.setWidthFull();
        Span error = new Span();
        error.getStyle().set("color", "var(--lumo-error-text-color)");
        error.setVisible(false);
        memorySelect.setEnabled(memorySettings.available());
        memorySelect.setHelperText(memorySettings.available()
                ? "Maximum app memory. Restart the desktop app after saving. Leave memory for Football Manager and your operating system."
                : "Available in the packaged desktop app. For Java launches, set -Xmx at startup.");
        DesktopMemoryPreset savedPreset = null;
        try {
            savedPreset = memorySettings.preset();
            memorySelect.setValue(savedPreset);
        } catch (IOException exception) {
            memorySelect.setEnabled(false);
            error.setText("Could not read the desktop memory setting. Check the app folder permissions.");
            error.setVisible(true);
        }
        DesktopMemoryPreset initialPreset = savedPreset;
        Span currentMemory = new Span(String.format(Locale.ROOT, "Current app limit: %.1f GB",
                Runtime.getRuntime().maxMemory() / (1024.0 * 1024 * 1024)));
        Select<ScoutingMode> scoutingSelect = new Select<>();
        scoutingSelect.setLabel("Scout reports");
        scoutingSelect.setItems(ScoutingMode.values());
        scoutingSelect.setItemLabelGenerator(ScoutingMode::label);
        scoutingSelect.setValue(scoutSettings.mode());
        scoutingSelect.setWidthFull();
        Span scoutingHelp = new Span("Reports use your club's best scout. In 20/20 mode, judging ability and potential are temporarily raised for each report and restored immediately afterwards. This choice is saved in the database.");
        scoutingHelp.getStyle().set("font-size", "var(--lumo-font-size-s)");
        Checkbox warnForLargeBatch = new Checkbox("Warn before scouting more than 100 players");
        warnForLargeBatch.setValue(scoutSettings.warnForLargeBatch());

        Span file = new Span("Stored in " + settings.settingsPath());
        file.getStyle()
                .set("font-size", "var(--lumo-font-size-xs)")
                .set("color", "var(--lumo-secondary-text-color)")
                .set("overflow-wrap", "anywhere");

        VerticalLayout layout = new VerticalLayout(currencySelect, memorySelect, currentMemory, error, file,
                scoutingSelect, scoutingHelp, warnForLargeBatch);
        layout.setPadding(false);
        layout.setSpacing(true);
        layout.addClassName("settings-content");
        dialog.add(layout);

        Button save = new Button("Save", VaadinIcon.CHECK.create(), event -> {
            boolean memoryChanged = memorySelect.isEnabled() && memorySelect.getValue() != null
                    && memorySelect.getValue() != initialPreset;
            MoneyCurrency chosenCurrency = currencySelect.getValue() == null ? MoneyCurrency.POUND : currencySelect.getValue();
            try {
                if (memoryChanged) memorySettings.save(memorySelect.getValue());
                settings.saveCurrency(chosenCurrency);
                scoutSettings.saveMode(scoutingSelect.getValue());
                scoutSettings.saveWarnForLargeBatch(warnForLargeBatch.getValue());
            } catch (IOException | IllegalStateException exception) {
                error.setText("Could not save settings. Check that the app folder is writable and try again.");
                error.setVisible(true);
                return;
            }
            currency = chosenCurrency;
            refreshSelectedTab();
            Notification.show(memoryChanged ? "Settings saved. Restart the desktop app to apply the memory limit."
                    : "Settings saved", 5000, Notification.Position.TOP_CENTER);
            dialog.close();
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button cancel = new Button("Cancel", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());
        dialog.getFooter().add(cancel, save);
        return dialog;
    }

    private void openPlayerFilterDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Player filter");
        dialog.setWidth("1280px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("filter-dialog");
        dialog.getElement().getThemeList().add("wide-dialog");

        TextField name = new TextField("Name contains");
        name.setValue(nullSafeValue(playerFilter.name()));
        Select<String> gender = new Select<>();
        gender.setLabel("Gender");
        gender.setItems("", "male", "female");
        gender.setItemLabelGenerator(value -> value == null || value.isBlank() ? "Any" : value);
        gender.setValue(nullSafeValue(playerFilter.gender()));
        ComboBox<String> playingNation = comboBox("Playing nation", players.findPlayingNations(), playerFilter.playingNation());
        ComboBox<String> playingCompetition = comboBox("Playing competition", players.findPlayingCompetitions(), playerFilter.playingCompetition());
        ComboBox<String> club = comboBox("Club", players.findClubs(), playerFilter.club());
        Checkbox withoutClub = new Checkbox("Only players without a club", playerFilter.withoutClubOnly());
        club.setEnabled(!withoutClub.getValue());
        withoutClub.addValueChangeListener(event -> {
            if (event.getValue()) {
                club.clear();
            }
            club.setEnabled(!event.getValue());
        });
        ComboBox<String> nationality = comboBox("Nationality", competitions.findNations(), playerFilter.nationality());
        nationality.setValue(nullSafeValue(playerFilter.nationality()));

        IntegerField ageMin = intField("Age min", playerFilter.ageMin(), 1, 80);
        IntegerField ageMax = intField("Age max", playerFilter.ageMax(), 1, 80);
        IntegerField heightMin = intField("Height min (cm)", playerFilter.heightMin(), 100, 230);
        IntegerField heightMax = intField("Height max (cm)", playerFilter.heightMax(), 100, 230);
        IntegerField currentRepMin = intField("Current rep min", defaultInt(playerFilter.currentReputationMin(), 1), 1, 10000);
        IntegerField currentRepMax = intField("Current rep max", playerFilter.currentReputationMax(), 1, 10000);
        IntegerField homeRepMin = intField("Home rep min", defaultInt(playerFilter.homeReputationMin(), 1), 1, 10000);
        IntegerField homeRepMax = intField("Home rep max", playerFilter.homeReputationMax(), 1, 10000);
        IntegerField worldRepMin = intField("World rep min", defaultInt(playerFilter.worldReputationMin(), 1), 1, 10000);
        IntegerField worldRepMax = intField("World rep max", playerFilter.worldReputationMax(), 1, 10000);
        IntegerField caMin = intField("CA min", defaultInt(playerFilter.caMin(), 1), 1, 200);
        IntegerField caMax = intField("CA max", playerFilter.caMax(), 1, 200);
        IntegerField paMin = intField("PA min", defaultInt(playerFilter.paMin(), 1), 1, 200);
        IntegerField paMax = intField("PA max", playerFilter.paMax(), 1, 200);
        LongField askingMin = new LongField("Asking price min", playerFilter.askingPriceMin());
        LongField askingMax = new LongField("Asking price max", playerFilter.askingPriceMax());
        LongField salaryMax = new LongField("Weekly Salary max", playerFilter.salaryMax());
        Checkbox transferListed = new Checkbox("Transfer listed only", playerFilter.transferListedOnly());
        Checkbox loanListed = new Checkbox("Loan listed only", playerFilter.loanListedOnly());
        DatePicker contractFrom = new DatePicker("Contract end from");
        contractFrom.setValue(playerFilter.contractEndDateFrom());
        DatePicker contractTo = new DatePicker("Contract end to");
        contractTo.setValue(playerFilter.contractEndDateTo());

        FormLayout basicFilters = new FormLayout(
                name, gender,
                playingNation, playingCompetition,
                ageMin, ageMax,
                heightMin, heightMax,
                club, withoutClub,
                nationality, salaryMax.field(),
                askingMin.field(), askingMax.field(),
                transferListed, loanListed,
                contractFrom, contractTo,
                caMin, caMax,
                paMin, paMax,
                currentRepMin, currentRepMax,
                homeRepMin, homeRepMax,
                worldRepMin, worldRepMax
                );
        basicFilters.setResponsiveSteps(
                new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("720px", 2));
        basicFilters.addClassName("filter-form");

        Map<String, PositionLevel> selectedPositions = new LinkedHashMap<>();
        for (FieldDef field : AttributeDefinitions.POSITION_FIELDS) {
            String column = PlayerColumnNames.toColumnName(field.name()).toUpperCase(Locale.ROOT);
            PositionLevel initial = PositionLevel.fromMinimum(playerFilter.positionMinimums().get(column));
            selectedPositions.put(column, initial);
        }

        VerticalLayout playerTab = new VerticalLayout(basicFilters);
        playerTab.setPadding(false);
        playerTab.setSpacing(true);
        playerTab.addClassName("filter-tab-content");

        Div positionFilterLayout = positionFilterField(selectedPositions);

        Map<String, IntegerField> attributeFields = new LinkedHashMap<>();
        Div attributeLayout = new Div();
        attributeLayout.setWidthFull();
        attributeLayout.addClassName("attribute-filter-grid");
        attributeLayout.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "repeat(6, minmax(180px, 1fr))")
                .set("gap", "16px")
                .set("align-items", "start");

        Tab filtersTab = new Tab("Filters");
        Tab positionsTab = new Tab("Positions");
        Tab attributesTab = new Tab("Attributes");
        Tabs dialogTabs = new Tabs(filtersTab, positionsTab, attributesTab);
        dialogTabs.addClassName("dialog-tabs");
        Div dialogContent = new Div(playerTab);
        dialogContent.setWidthFull();
        dialogContent.addClassName("dialog-content");
        dialogContent.addClassName("filter-dialog-content");
        dialogTabs.addSelectedChangeListener(event -> {
            dialogContent.removeAll();
            if (event.getSelectedTab() == filtersTab) {
                dialogContent.add(playerTab);
            } else if (event.getSelectedTab() == positionsTab) {
                dialogContent.add(positionFilterLayout);
            } else {
                createAttributeFields(attributeFields, attributeLayout);
                dialogContent.add(attributeLayout);
            }
        });

        Button apply = new Button("Apply filters", VaadinIcon.CHECK.create(), event -> {
            PlayerFilterCriteria next = buildPlayerFilterFromDialog(
                    name, gender, playingNation, playingCompetition, club, nationality,
                    ageMin, ageMax, heightMin, heightMax,
                    currentRepMin, currentRepMax, homeRepMin, homeRepMax,
                    worldRepMin, worldRepMax, caMin, caMax, paMin, paMax,
                    askingMin, askingMax, salaryMax, contractFrom, contractTo,
                    transferListed, loanListed, withoutClub,
                    selectedPositions, attributeFields, attributeLayout);
            if (next == null) {
                return;
            }
            playerFilter = next;
            showPlayers();
            dialog.close();
        });
        apply.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        ComboBox<String> savedSets = new ComboBox<>("Saved sets");
        savedSets.setPlaceholder("Select a saved set");
        savedSets.setItems(savedPlayerFilters.keySet());
        savedSets.setWidth("220px");
        Button loadSet = new Button("Load", VaadinIcon.UPLOAD.create(), event -> {
            String selected = savedSets.getValue();
            PlayerFilterCriteria saved = selected == null ? null : savedPlayerFilters.get(selected);
            if (saved == null) {
                Notification.show("Select a saved set first.", 2500, Notification.Position.TOP_CENTER);
                return;
            }
            playerFilter = saved;
            showPlayers();
            Notification.show("Filter set \"" + selected + "\" applied.", 2500, Notification.Position.TOP_CENTER);
            dialog.close();
        });
        TextField setName = new TextField("Set name");
        setName.setPlaceholder("Name this filter");
        setName.setWidth("200px");
        Button saveSet = new Button("Save", VaadinIcon.CHECK.create(), event -> {
            String setLabel = setName.getValue() == null ? "" : setName.getValue().trim();
            if (setLabel.isEmpty()) {
                Notification.show("Enter a name for the filter set.", 2500, Notification.Position.TOP_CENTER);
                return;
            }
            PlayerFilterCriteria next = buildPlayerFilterFromDialog(
                    name, gender, playingNation, playingCompetition, club, nationality,
                    ageMin, ageMax, heightMin, heightMax,
                    currentRepMin, currentRepMax, homeRepMin, homeRepMax,
                    worldRepMin, worldRepMax, caMin, caMax, paMin, paMax,
                    askingMin, askingMax, salaryMax, contractFrom, contractTo,
                    transferListed, loanListed, withoutClub,
                    selectedPositions, attributeFields, attributeLayout);
            if (next == null) {
                return;
            }
            savedPlayerFilters.put(setLabel, next);
            savedSets.setItems(savedPlayerFilters.keySet());
            savedSets.setValue(setLabel);
            Notification.show("Filter set \"" + setLabel + "\" saved.", 2500, Notification.Position.TOP_CENTER);
        });
        Button deleteSet = new Button("Delete", VaadinIcon.TRASH.create(), event -> {
            String selected = savedSets.getValue();
            if (selected == null || savedPlayerFilters.remove(selected) == null) {
                Notification.show("Select a saved set first.", 2500, Notification.Position.TOP_CENTER);
                return;
            }
            savedSets.setItems(savedPlayerFilters.keySet());
            savedSets.clear();
            Notification.show("Filter set \"" + selected + "\" deleted.", 2500, Notification.Position.TOP_CENTER);
        });
        deleteSet.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR);
        HorizontalLayout savedRow = new HorizontalLayout(savedSets, loadSet, setName, saveSet, deleteSet);
        savedRow.setAlignItems(HorizontalLayout.Alignment.END);
        savedRow.setWidthFull();
        savedRow.addClassName("saved-filter-row");

        Button clear = new Button("Clear", VaadinIcon.TRASH.create(), event -> {
            playerFilter = PlayerFilterCriteria.empty();
            updateStatus(null);
            showPlayers();
            dialog.close();
        });
        Button cancel = new Button("Cancel", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());

        VerticalLayout filterBody = new VerticalLayout(savedRow, dialogTabs, dialogContent);
        filterBody.setPadding(false);
        filterBody.setSpacing(true);
        dialog.add(filterBody);
        dialog.getFooter().add(clear, cancel, apply);
        dialog.open();
    }

    PlayerFilterCriteria buildPlayerFilterFromDialog(
            TextField name,
            Select<String> gender,
            ComboBox<String> playingNation,
            ComboBox<String> playingCompetition,
            ComboBox<String> club,
            ComboBox<String> nationality,
            IntegerField ageMin,
            IntegerField ageMax,
            IntegerField heightMin,
            IntegerField heightMax,
            IntegerField currentRepMin,
            IntegerField currentRepMax,
            IntegerField homeRepMin,
            IntegerField homeRepMax,
            IntegerField worldRepMin,
            IntegerField worldRepMax,
            IntegerField caMin,
            IntegerField caMax,
            IntegerField paMin,
            IntegerField paMax,
            LongField askingMin,
            LongField askingMax,
            LongField salaryMax,
            DatePicker contractFrom,
            DatePicker contractTo,
            Checkbox transferListed,
            Checkbox loanListed,
            Checkbox withoutClub,
            Map<String, PositionLevel> selectedPositions,
            Map<String, IntegerField> attributeFields,
            Div attributeLayout) {
        createAttributeFields(attributeFields, attributeLayout);
        if (!validPlayerFilter(
                currentRepMin, currentRepMax,
                homeRepMin, homeRepMax,
                worldRepMin, worldRepMax,
                caMin, caMax,
                paMin, paMax,
                heightMin, heightMax,
                attributeFields)) {
            return null;
        }
        return new PlayerFilterCriteria(
                name.getValue(),
                gender.getValue(),
                playingNation.getValue(),
                playingCompetition.getValue(),
                withoutClub.getValue() ? "" : club.getValue(),
                ageMin.getValue(), ageMax.getValue(),
                heightMin.getValue(), heightMax.getValue(),
                nationality.getValue(),
                defaultInt(currentRepMin.getValue(), 1), currentRepMax.getValue(),
                defaultInt(homeRepMin.getValue(), 1), homeRepMax.getValue(),
                defaultInt(worldRepMin.getValue(), 1), worldRepMax.getValue(),
                defaultInt(caMin.getValue(), 1), caMax.getValue(),
                defaultInt(paMin.getValue(), 1), paMax.getValue(),
                contractFrom.getValue(), contractTo.getValue(),
                askingMin.value(), askingMax.value(),
                salaryMax.value(),
                transferListed.getValue(), loanListed.getValue(), withoutClub.getValue(),
                selectedPositionMinimums(selectedPositions),
                selectedAttributeMinimums(attributeFields));
    }

    private void openStaffFilterDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Staff filter");
        dialog.setWidth("1200px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("filter-dialog");

        TextField name = new TextField("Name contains");
        name.setValue(nullSafeValue(staffFilter.name()));
        Select<String> gender = new Select<>();
        gender.setLabel("Gender");
        gender.setItems("", "male", "female");
        gender.setItemLabelGenerator(value -> value == null || value.isBlank() ? "Any" : value);
        gender.setValue(nullSafeValue(staffFilter.gender()));
        List<StaffEntity> staffRows = staff.findAllStaff();
        ComboBox<String> nationality = comboBox("Nationality", distinctStaffValues(staffRows, "nationality"), staffFilter.nationality());
        ComboBox<String> club = comboBox("Club", distinctStaffValues(staffRows, "club"), staffFilter.club());
        ComboBox<String> division = comboBox("Division", distinctStaffValues(staffRows, "division"), staffFilter.division());
        ComboBox<String> job = comboBox("Job", distinctStaffValues(staffRows, "job"), staffFilter.job());
        IntegerField ageMin = intField("Age min", staffFilter.ageMin(), 16, 100);
        IntegerField ageMax = intField("Age max", staffFilter.ageMax(), 16, 100);
        IntegerField caMin = intField("CA min", staffFilter.caMin(), 1, 200);
        IntegerField caMax = intField("CA max", staffFilter.caMax(), 1, 200);
        IntegerField paMin = intField("PA min", staffFilter.paMin(), 1, 200);
        IntegerField paMax = intField("PA max", staffFilter.paMax(), 1, 200);
        IntegerField currentRepMin = intField("Current reputation min", staffFilter.currentReputationMin(), 1, 10000);
        IntegerField worldRepMin = intField("World reputation min", staffFilter.worldReputationMin(), 1, 10000);
        LongField salaryMax = new LongField("Weekly salary max", staffFilter.salaryWeeklyMax());
        DatePicker contractFrom = new DatePicker("Contract end from");
        contractFrom.setValue(staffFilter.contractEndDateFrom());
        DatePicker contractTo = new DatePicker("Contract end to");
        contractTo.setValue(staffFilter.contractEndDateTo());

        FormLayout basic = new FormLayout(name, gender, nationality, club, division, job,
                ageMin, ageMax, caMin, caMax, paMin, paMax, currentRepMin, worldRepMin,
                salaryMax.field(), contractFrom, contractTo);
        basic.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("720px", 2));

        Map<String, IntegerField> attributeFields = new LinkedHashMap<>();
        Div attributeLayout = new Div();
        attributeLayout.setWidthFull();
        attributeLayout.getStyle().set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fit, minmax(220px, 1fr))").set("gap", "16px");
        for (StaffAttributeDefinitions.StaffAttribute attribute : StaffAttributeDefinitions.ALL) {
            IntegerField field = intField(attribute.label() + " min", staffFilter.attributeMinimums().get(attribute.key()), 1, 20);
            field.setWidthFull();
            attributeFields.put(attribute.key(), field);
            attributeLayout.add(field);
        }

        Map<String, Select<String>> coachingRoleFields = new LinkedHashMap<>();
        Div coachingRoleLayout = new Div();
        coachingRoleLayout.setWidthFull();
        coachingRoleLayout.getStyle().set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fit, minmax(240px, 1fr))").set("gap", "16px");
        List<String> starChoices = List.of("", "0.5", "1.0", "1.5", "2.0", "2.5", "3.0", "3.5", "4.0", "4.5", "5.0");
        for (StaffRoleRatingCalculator.RoleDefinition role : StaffRoleRatingCalculator.ROLES) {
            Select<String> field = new Select<>();
            field.setLabel(role.label());
            field.setItems(starChoices);
            field.setItemLabelGenerator(value -> value == null || value.isBlank() ? "Any rating"
                    : value + " stars or better");
            Double selected = staffFilter.coachingRoleMinimumStars().get(role.key());
            field.setValue(selected == null ? "" : String.format(Locale.ROOT, "%.1f", selected));
            coachingRoleFields.put(role.key(), field);
            coachingRoleLayout.add(field);
        }
        Span coachingRoleExplanation = new Span(
                "Set a minimum for one or more assignments. A coach must meet every selected minimum.");
        coachingRoleExplanation.addClassName("filter-help-text");
        VerticalLayout coachingRoles = new VerticalLayout(coachingRoleExplanation, coachingRoleLayout);
        coachingRoles.setPadding(false);
        coachingRoles.setSpacing(true);

        Tab filtersTab = new Tab("Filters");
        Tab attributesTab = new Tab("Attributes");
        Tab coachingRolesTab = new Tab("Coaching roles");
        Tabs dialogTabs = new Tabs(filtersTab, attributesTab, coachingRolesTab);
        dialogTabs.addClassName("dialog-tabs");
        Div dialogContent = new Div(basic);
        dialogContent.setWidthFull();
        dialogContent.addClassName("dialog-content");
        dialogContent.addClassName("filter-dialog-content");
        dialogTabs.addSelectedChangeListener(event -> {
            dialogContent.removeAll();
            dialogContent.add(event.getSelectedTab() == attributesTab ? attributeLayout
                    : event.getSelectedTab() == coachingRolesTab ? coachingRoles : basic);
        });

        Button apply = new Button("Apply filters", VaadinIcon.CHECK.create(), event -> {
            if (!validRange("Age", ageMin.getValue(), ageMax.getValue())
                    || !validRange("CA", caMin.getValue(), caMax.getValue())
                    || !validRange("PA", paMin.getValue(), paMax.getValue())
                    || contractFrom.getValue() != null && contractTo.getValue() != null
                    && contractFrom.getValue().isAfter(contractTo.getValue())) {
                if (contractFrom.getValue() != null && contractTo.getValue() != null
                        && contractFrom.getValue().isAfter(contractTo.getValue())) {
                    Notification.show("Contract end from must be on or before contract end to", 5000, Notification.Position.TOP_CENTER);
                }
                return;
            }
            Map<String, Integer> minimums = new LinkedHashMap<>();
            attributeFields.forEach((key, field) -> { if (field.getValue() != null) minimums.put(key, field.getValue()); });
            Map<String, Double> roleMinimums = new LinkedHashMap<>();
            coachingRoleFields.forEach((key, field) -> {
                if (field.getValue() != null && !field.getValue().isBlank()) {
                    roleMinimums.put(key, Double.parseDouble(field.getValue()));
                }
            });
            staffFilter = new StaffFilterCriteria(name.getValue(), gender.getValue(), nationality.getValue(),
                    club.getValue(), division.getValue(), job.getValue(), ageMin.getValue(), ageMax.getValue(),
                    caMin.getValue(), caMax.getValue(), paMin.getValue(), paMax.getValue(), currentRepMin.getValue(),
                    worldRepMin.getValue(), salaryMax.value(), contractFrom.getValue(), contractTo.getValue(), minimums,
                    "", null, roleMinimums);
            showStaff();
            dialog.close();
        });
        apply.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button clear = new Button("Clear", VaadinIcon.TRASH.create(), event -> {
            staffFilter = StaffFilterCriteria.empty();
            showStaff();
            updateStatus(null);
            dialog.close();
        });
        Button cancel = new Button("Cancel", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());
        dialog.add(dialogTabs, dialogContent);
        dialog.getFooter().add(clear, cancel, apply);
        dialog.open();
    }

    private void openClubFilterDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Club filter");
        dialog.setWidth("1280px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("filter-dialog");

        List<ClubEntity> clubRows = clubs.findAllClubs();
        ComboBox<String> name = comboBox("Name", distinctColumnValues(clubRows, "NAME"), clubFilter.name());
        ComboBox<String> competition = comboBox("Competition", distinctColumnValues(clubRows, "COMPETITION"), clubFilter.competition());
        ComboBox<String> nation = comboBox("Nation", distinctColumnValues(clubRows, "NATION"), clubFilter.nation());

        IntegerField reputationMin = intField("Reputation min", clubFilter.reputationMin(), 1, 10000);
        IntegerField reputationMax = intField("Reputation max", clubFilter.reputationMax(), 1, 10000);
        LongField balanceMin = new LongField("Balance min", clubFilter.balanceMin());
        LongField balanceMax = new LongField("Balance max", clubFilter.balanceMax());
        LongField transferMin = new LongField("Transfer budget min", clubFilter.transferBudgetMin());
        LongField transferMax = new LongField("Transfer budget max", clubFilter.transferBudgetMax());
        LongField payrollMin = new LongField("Payroll budget min", clubFilter.payrollBudgetMin());
        LongField payrollMax = new LongField("Payroll budget max", clubFilter.payrollBudgetMax());

        FormLayout filters = new FormLayout(
                name, competition,
                nation,
                reputationMin, reputationMax,
                balanceMin.field(), balanceMax.field(),
                transferMin.field(), transferMax.field(),
                payrollMin.field(), payrollMax.field());
        filters.setResponsiveSteps(
                new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("720px", 2));
        filters.addClassName("filter-form");

        Div dialogContent = new Div(filters);
        dialogContent.setWidthFull();
        dialogContent.addClassName("dialog-content");
        dialogContent.addClassName("filter-dialog-content");

        Button apply = new Button("Apply filters", VaadinIcon.CHECK.create(), event -> {
            if (!validIntegerField(reputationMin, 1, 10000)
                    || !validIntegerField(reputationMax, 1, 10000)
                    || !validRange("Reputation", reputationMin.getValue(), reputationMax.getValue())
                    || !validRange("Balance", balanceMin.value(), balanceMax.value())
                    || !validRange("Transfer budget", transferMin.value(), transferMax.value())
                    || !validRange("Payroll budget", payrollMin.value(), payrollMax.value())) {
                return;
            }
            clubFilter = new ClubFilterCriteria(
                    name.getValue(),
                    competition.getValue(),
                    nation.getValue(),
                    reputationMin.getValue(), reputationMax.getValue(),
                    balanceMin.value(), balanceMax.value(),
                    transferMin.value(), transferMax.value(),
                    payrollMin.value(), payrollMax.value());
            showClubs();
            dialog.close();
        });
        apply.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button clear = new Button("Clear", VaadinIcon.TRASH.create(), event -> {
            clubFilter = ClubFilterCriteria.empty();
            showClubs();
            updateStatus(null);
            dialog.close();
        });
        Button cancel = new Button("Cancel", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());

        dialog.add(dialogContent);
        dialog.getFooter().add(clear, cancel, apply);
        dialog.open();
    }

    private void openCompetitionFilterDialog() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Competition filter");
        dialog.setWidth("1280px");
        dialog.setMaxWidth("calc(100vw - 32px)");
        dialog.getElement().getThemeList().add("professional-dialog");
        dialog.getElement().getThemeList().add("filter-dialog");

        ComboBox<String> name = comboBox("Name", competitions.findNames(), competitionFilter.name());
        ComboBox<String> nation = comboBox("Nation", competitions.findNations(), competitionFilter.nation());
        ComboBox<String> gender = comboBox("Gender", competitions.findGenders(), competitionFilter.gender());
        IntegerField reputationMin = intField("Reputation min", competitionFilter.reputationMin(), 1, 10000);
        IntegerField reputationMax = intField("Reputation max", competitionFilter.reputationMax(), 1, 10000);

        FormLayout filters = new FormLayout(
                name, nation,
                reputationMin, reputationMax,
                gender);
        filters.setResponsiveSteps(
                new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("720px", 2));
        filters.addClassName("filter-form");

        Div dialogContent = new Div(filters);
        dialogContent.setWidthFull();
        dialogContent.addClassName("dialog-content");
        dialogContent.addClassName("filter-dialog-content");

        Button apply = new Button("Apply filters", VaadinIcon.CHECK.create(), event -> {
            if (!validIntegerField(reputationMin, 1, 10000)
                    || !validIntegerField(reputationMax, 1, 10000)
                    || !validRange("Reputation", reputationMin.getValue(), reputationMax.getValue())) {
                return;
            }
            competitionFilter = new CompetitionFilterCriteria(
                    name.getValue(),
                    nation.getValue(),
                    reputationMin.getValue(),
                    reputationMax.getValue(),
                    gender.getValue());
            showCompetitions();
            dialog.close();
        });
        apply.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button clear = new Button("Clear", VaadinIcon.TRASH.create(), event -> {
            competitionFilter = CompetitionFilterCriteria.empty();
            showCompetitions();
            updateStatus(null);
            dialog.close();
        });
        Button cancel = new Button("Cancel", VaadinIcon.CLOSE_SMALL.create(), event -> dialog.close());

        dialog.add(dialogContent);
        dialog.getFooter().add(clear, cancel, apply);
        dialog.open();
    }

    private void updateStatus(DatabaseLoadAllService.LoadAllResult result) {
        if (result == null) {
            status.setText("Players " + players.countPlayers()
                    + " | Staff " + staff.countStaff()
                    + " | Clubs " + clubs.countClubs()
                    + " | Competitions " + competitions.countCompetitions());
            return;
        }
        status.setText("PID " + result.pid()
                + " | Game date " + nullSafe(result.gameDate())
                + " | Players " + result.players()
                + " | Staff " + result.staff()
                + " | Clubs " + result.clubs()
                + " | Competitions " + result.competitions());
    }

    private void setFilterActive(boolean active) {
        filterButton.setText(active ? "Filter active" : "Filter");
        filterButton.getElement().getClassList().set("has-filter", active);
    }

    private static String display(Object value) {
        return value == null ? "" : Objects.toString(value);
    }

    private String displayColumn(String column, Object value) {
        if ("CONDITION".equals(column) || "SHARPNESS".equals(column)) return fitnessPercentage(value);
        if (value == null && java.util.Set.of("MATCH_LOAD", "TRAINING_LOAD", "INJURY_SUSCEPTIBILITY",
                "OVERALL_RISK", "FATIGUE").contains(column)) return "Unknown";
        if ("SALARY_WEEKLY_RAW".equals(column)) {
            return salaryWeeklyDisplay(value);
        }
        return MONEY_COLUMNS.contains(column) ? moneyDisplay(value) : display(value);
    }

    private String salaryWeeklyDisplay(Object value) {
        Long pounds = sortableLong(value);
        if (pounds == null) {
            return "";
        }
        MoneyCurrency selected = currency == null ? MoneyCurrency.POUND : currency;
        long roundedPounds = roundDisplayedWeeklySalary(pounds);
        long converted = convertPounds(roundedPounds, selected);
        if (selected != MoneyCurrency.POUND) {
            converted = roundDisplayedWeeklySalaryCurrency(converted);
        }
        return selected.symbol() + NumberFormat.getIntegerInstance(Locale.US).format(converted);
    }

    private String moneyDisplay(Object value) {
        Long pounds = sortableLong(value);
        if (pounds == null) {
            return "";
        }
        MoneyCurrency selected = currency == null ? MoneyCurrency.POUND : currency;
        long converted = convertPounds(pounds, selected);
        if (selected != MoneyCurrency.POUND) {
            converted = roundDisplayedCurrencyAmount(converted);
        }
        return selected.symbol() + NumberFormat.getIntegerInstance(Locale.US).format(converted);
    }

    private static long convertPounds(long pounds, MoneyCurrency selected) {
        return BigDecimal.valueOf(pounds)
                .multiply(selected.rateFromPounds())
                .setScale(0, RoundingMode.HALF_UP)
                .longValue();
    }

    private static String heightDisplay(PlayerEntity player) {
        Integer cm = player.getHeightCm();
        if (cm == null || cm <= 0) {
            return "";
        }
        int totalInches = (int) Math.round(cm / 2.54);
        return cm + " cm (" + (totalInches / 12) + "'" + (totalInches % 12) + "\")";
    }

    private static FormLayout detailLayout(List<DetailField> fields) {
        FormLayout layout = new FormLayout();
        layout.addClassName("detail-grid");
        layout.setResponsiveSteps(
                new FormLayout.ResponsiveStep("0", 1),
                new FormLayout.ResponsiveStep("720px", 2));
        fields.stream()
                .map(field -> detailField(field.label(), field.value()))
                .forEach(layout::add);
        return layout;
    }

    private static Div profileHeader(String name, String subtitle, List<DetailField> fields) {
        Span avatar = new Span();
        avatar.add(VaadinIcon.USER.create());
        avatar.addClassName("profile-avatar");
        H2 title = new H2(display(name));
        Span description = new Span(display(subtitle));
        Div identity = new Div(title, description);
        identity.addClassName("profile-identity");
        Div statistics = new Div();
        statistics.addClassName("profile-statistics");
        fields.forEach(field -> statistics.add(detailField(field.label(), field.value())));
        Div header = new Div(avatar, identity, statistics);
        header.addClassName("profile-header");
        return header;
    }

    private static Div detailField(String label, Object value) {
        Span labelText = new Span(label);
        labelText.addClassName("detail-label");
        Span valueText = new Span(display(value));
        valueText.addClassName("detail-value");
        Div field = new Div(labelText, valueText);
        field.addClassName("detail-field");
        return field;
    }

    private static Div positionField(PlayerEntity player) {
        Div field = new Div();
        field.addClassName("position-pitch");
        field.getStyle()
                .set("position", "relative")
                .set("display", "grid")
                .set("grid-template-rows", "repeat(6, 1fr)")
                .set("gap", "6px")
                .set("width", "min(320px, 100%)")
                .set("aspect-ratio", "2 / 3")
                .set("margin", "0 auto")
                .set("padding", "10px")
                .set("box-sizing", "border-box")
                .set("border", "2px solid #d1fae5")
                .set("border-radius", "8px")
                .set("background", "linear-gradient(90deg, #064e3b 0%, #065f46 50%, #064e3b 100%)")
                .set("overflow", "hidden");

        addFieldLine(field, "50%", "0", "100%", "2px", "#d1fae580", "translateY(-1px)");
        addFieldLine(field, "50%", "50%", "68px", "68px", "#d1fae580", "translate(-50%, -50%)");
        addPenaltyBox(field, "top");
        addPenaltyBox(field, "bottom");

        field.add(
                positionFieldRow(positionRow(null, pos(player, "ST", "Striker"), null)),
                positionFieldRow(List.of(pos(player, "AML", "AttackingMidfielderLeft"), pos(player, "AMC", "AttackingMidfielderCentral"), pos(player, "AMR", "AttackingMidfielderRight"))),
                positionFieldRow(List.of(pos(player, "ML", "MidfielderLeft"), pos(player, "MC", "MidfielderCentral"), pos(player, "MR", "MidfielderRight"))),
                positionFieldRow(List.of(pos(player, "WBL", "WingBackLeft"), pos(player, "DMC", "DefensiveMidfielder"), pos(player, "WBR", "WingBackRight"))),
                positionFieldRow(List.of(pos(player, "DL", "DefenderLeft"), pos(player, "DC", "DefenderCentral"), pos(player, "DR", "DefenderRight"))),
                positionFieldRow(positionRow(null, pos(player, "GK", "Goalkeeper"), null))
        );
        return field;
    }

    private static Div positionFilterField(Map<String, PositionLevel> selectedPositions) {
        Div field = emptyField();
        field.add(
                positionFilterRow(blank(), positionFilterTile("ST", "Striker", "STRIKER", selectedPositions), blank()),
                positionFilterRow(
                        positionFilterTile("AML", "Attacking Midfielder Left", "ATTACKING_MIDFIELDER_LEFT", selectedPositions),
                        positionFilterTile("AMC", "Attacking Midfielder Central", "ATTACKING_MIDFIELDER_CENTRAL", selectedPositions),
                        positionFilterTile("AMR", "Attacking Midfielder Right", "ATTACKING_MIDFIELDER_RIGHT", selectedPositions)),
                positionFilterRow(
                        positionFilterTile("ML", "Midfielder Left", "MIDFIELDER_LEFT", selectedPositions),
                        positionFilterTile("MC", "Midfielder Central", "MIDFIELDER_CENTRAL", selectedPositions),
                        positionFilterTile("MR", "Midfielder Right", "MIDFIELDER_RIGHT", selectedPositions)),
                positionFilterRow(
                        positionFilterTile("WBL", "Wing Back Left", "WING_BACK_LEFT", selectedPositions),
                        positionFilterTile("DMC", "Defensive Midfielder", "DEFENSIVE_MIDFIELDER", selectedPositions),
                        positionFilterTile("WBR", "Wing Back Right", "WING_BACK_RIGHT", selectedPositions)),
                positionFilterRow(
                        positionFilterTile("DL", "Defender Left", "DEFENDER_LEFT", selectedPositions),
                        positionFilterTile("DC", "Defender Central", "DEFENDER_CENTRAL", selectedPositions),
                        positionFilterTile("DR", "Defender Right", "DEFENDER_RIGHT", selectedPositions)),
                positionFilterRow(blank(), positionFilterTile("GK", "Goalkeeper", "GOALKEEPER", selectedPositions), blank())
        );
        return field;
    }

    private static Div emptyField() {
        Div field = new Div();
        field.addClassName("position-pitch");
        field.addClassName("position-filter-pitch");
        field.getStyle()
                .set("position", "relative")
                .set("display", "grid")
                .set("grid-template-rows", "repeat(6, 1fr)")
                .set("gap", "7px")
                .set("width", "min(360px, 100%)")
                .set("aspect-ratio", "2 / 3")
                .set("margin", "0 auto")
                .set("padding", "12px")
                .set("box-sizing", "border-box")
                .set("border", "2px solid #d1fae5")
                .set("border-radius", "8px")
                .set("background", "linear-gradient(90deg, #064e3b 0%, #065f46 50%, #064e3b 100%)")
                .set("overflow", "hidden");
        addFieldLine(field, "50%", "0", "100%", "2px", "#d1fae580", "translateY(-1px)");
        addFieldLine(field, "50%", "50%", "76px", "76px", "#d1fae580", "translate(-50%, -50%)");
        addPenaltyBox(field, "top");
        addPenaltyBox(field, "bottom");
        return field;
    }

    private static List<PositionTile> positionRow(PositionTile left, PositionTile center, PositionTile right) {
        List<PositionTile> row = new ArrayList<>();
        row.add(left);
        row.add(center);
        row.add(right);
        return row;
    }

    private static PositionTile pos(PlayerEntity player, String label, String fieldName) {
        String column = PlayerColumnNames.toColumnName(fieldName).toUpperCase(Locale.ROOT);
        return new PositionTile(label, displayName(fieldName), player.getColumnValue(column));
    }

    private static Div positionFieldRow(List<PositionTile> positions) {
        Div row = new Div();
        row.addClassName("position-row");
        row.getStyle()
                .set("position", "relative")
                .set("z-index", "1")
                .set("display", "grid")
                .set("grid-template-columns", "repeat(3, minmax(0, 1fr))")
                .set("gap", "6px")
                .set("align-items", "center");
        positions.forEach(position -> row.add(position == null ? new Div() : positionFieldTile(position)));
        return row;
    }

    private static Div positionFilterRow(Component... positions) {
        Div row = new Div();
        row.addClassName("position-row");
        row.getStyle()
                .set("position", "relative")
                .set("z-index", "1")
                .set("display", "grid")
                .set("grid-template-columns", "repeat(3, minmax(0, 1fr))")
                .set("gap", "7px")
                .set("align-items", "center");
        row.add(positions);
        return row;
    }

    private static Div blank() {
        return new Div();
    }

    private static Button positionFilterTile(
            String shortName,
            String fullName,
            String column,
            Map<String, PositionLevel> selectedPositions) {
        PositionLevel initial = selectedPositions.getOrDefault(column, PositionLevel.CANNOT);
        Button button = new Button(filterPositionLabel(shortName, initial));
        button.addClassName("position-filter-tile");
        button.getElement().setProperty("title", fullName);
        button.setWidthFull();
        button.getStyle()
                .set("min-width", "0")
                .set("min-height", "38px")
                .set("padding", "6px 4px")
                .set("font-size", "var(--lumo-font-size-xs)")
                .set("font-weight", "800")
                .set("line-height", "1.1")
                .set("white-space", "normal");
        applyPositionColor(button, initial);
        button.addClickListener(event -> {
            PositionLevel next = selectedPositions.getOrDefault(column, PositionLevel.CANNOT).next();
            selectedPositions.put(column, next);
            button.setText(filterPositionLabel(shortName, next));
            applyPositionColor(button, next);
        });
        return button;
    }

    private static Div positionFieldTile(PositionTile position) {
        Span label = new Span(position.shortName());
        label.getStyle().set("font-weight", "800").set("line-height", "1");
        Span value = new Span(display(position.value()) + " - " + PositionTextFormatter.positionLevelText(position.value()));
        value.getStyle()
                .set("font-size", "var(--lumo-font-size-xs)")
                .set("line-height", "1.15")
                .set("text-align", "center");
        Div tile = new Div(label, value);
        tile.addClassName("position-tile");
        PositionLevel level = PositionLevel.fromScore(position.value());
        tile.getElement().setProperty("title", position.fullName());
        tile.getStyle()
                .set("min-width", "0")
                .set("display", "flex")
                .set("flex-direction", "column")
                .set("align-items", "center")
                .set("justify-content", "center")
                .set("gap", "3px")
                .set("padding", "5px 4px")
                .set("min-height", "42px")
                .set("border-radius", "8px")
                .set("background", level.color)
                .set("color", level.textColor)
                .set("border", "1px solid rgba(255,255,255,.55)")
                .set("box-shadow", "0 1px 3px rgba(0,0,0,.22)");
        return tile;
    }

    private static void addFieldLine(Div field, String top, String left, String width, String height, String color, String transform) {
        Div line = new Div();
        line.getStyle()
                .set("position", "absolute")
                .set("top", top)
                .set("left", left)
                .set("width", width)
                .set("height", height)
                .set("border", "2px solid " + color)
                .set("border-radius", "999px")
                .set("transform", transform)
                .set("box-sizing", "border-box")
                .set("pointer-events", "none");
        field.add(line);
    }

    private static void addPenaltyBox(Div field, String side) {
        Div box = new Div();
        box.getStyle()
                .set("position", "absolute")
                .set(side, "-2px")
                .set("left", "50%")
                .set("width", "44%")
                .set("height", "15%")
                .set("border", "2px solid #d1fae580")
                .set("border-" + side, "0")
                .set("transform", "translateX(-50%)")
                .set("box-sizing", "border-box")
                .set("pointer-events", "none");
        field.add(box);
    }

    private static void renderAttributeColumns(
            Div container,
            PlayerEntity player,
            boolean showGoalkeeping,
            Map<String, String> rolePriorities) {
        container.removeAll();
        Div columns = new Div();
        columns.addClassName("attribute-columns");
        columns.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fit, minmax(170px, 1fr))")
                .set("gap", "16px")
                .set("align-items", "start");
        PlayerAttributeCatalog.categories(showGoalkeeping).forEach(category -> columns.add(attributeCategory(player, category, rolePriorities)));
        container.add(columns);
    }

    private static Div attributeCategory(
            PlayerEntity player,
            PlayerAttributeCatalog.AttributeCategory category,
            Map<String, String> rolePriorities) {
        Span title = new Span(category.name());
        title.getStyle()
                .set("font-weight", "700")
                .set("padding-bottom", "6px")
                .set("border-bottom", "1px solid var(--lumo-contrast-20pct)");
        Div column = new Div(title);
        column.addClassName("attribute-category");
        column.getStyle()
                .set("display", "flex")
                .set("flex-direction", "column")
                .set("gap", "4px");
        for (PlayerAttributeCatalog.AttributeDefinition attribute : category.attributes()) {
            Object value = attributeValue(player, attribute.columnName());
            column.add(attributeRow(attribute.displayName(), value, rolePriority(rolePriorities, attribute.columnName())));
        }
        return column;
    }

    private static Div attributeRow(String label, Object value, String rolePriority) {
        Span labelText = new Span(label);
        labelText.getStyle().set("color", "var(--lumo-secondary-text-color)");
        Span valueText = new Span(display(value));
        valueText.getStyle()
                .set("font-weight", "600")
                .set("text-align", "right")
                .set("color", scoreColor(value));
        Div row = new Div(labelText, valueText);
        row.addClassName("attribute-row");
        row.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "1fr auto")
                .set("gap", "8px")
                .set("font-size", "var(--lumo-font-size-s)")
                .set("line-height", "1.3")
                .set("padding", "2px 4px")
                .set("border-radius", "4px");
        if ("primary".equals(rolePriority)) {
            row.addClassName("role-primary");
        } else if ("secondary".equals(rolePriority)) {
            row.addClassName("role-secondary");
        }
        return row;
    }

    private static Object attributeValue(PlayerEntity player, String columnName) {
        return columnName == null ? null : player.getColumnValue(columnName);
    }

    private static String rolePriority(Map<String, String> rolePriorities, String columnName) {
        return columnName == null ? null : rolePriorities.get(columnName.toLowerCase(Locale.ROOT));
    }

    private static String scoreColor(Object value) {
        Long score = sortableLong(value);
        if (score == null) {
            return "var(--lumo-secondary-text-color)";
        }
        if (score <= 5) {
            return "var(--fmai-score-low)";
        }
        if (score <= 10) {
            return "var(--fmai-score-average)";
        }
        if (score <= 15) {
            return "var(--fmai-score-good)";
        }
        return "var(--fmai-score-excellent)";
    }

    private static ComboBox<String> roleComboBox(String label, String phase) {
        ComboBox<String> comboBox = new ComboBox<>(label);
        comboBox.setItems(PlayerRoleAttributeCatalog.roles(phase));
        comboBox.setClearButtonVisible(true);
        comboBox.setWidth("260px");
        return comboBox;
    }

    private static Map<String, String> selectedRolePriorities(ComboBox<String> inPossessionRole, ComboBox<String> outOfPossessionRole) {
        if (inPossessionRole.getValue() != null && !inPossessionRole.getValue().isBlank()) {
            return PlayerRoleAttributeCatalog.priorities(PlayerRoleAttributeCatalog.IN_POSSESSION, inPossessionRole.getValue());
        }
        if (outOfPossessionRole.getValue() != null && !outOfPossessionRole.getValue().isBlank()) {
            return PlayerRoleAttributeCatalog.priorities(PlayerRoleAttributeCatalog.OUT_OF_POSSESSION, outOfPossessionRole.getValue());
        }
        return Map.of();
    }

    private static boolean isGoalkeeper(PlayerEntity player) {
        Integer goalkeeper = player.getGoalkeeper();
        return goalkeeper != null && goalkeeper >= 15;
    }

    private static int comparePlayerColumn(PlayerEntity left, PlayerEntity right, PlayerColumn column) {
        if (NUMERIC_SORT_COLUMNS.contains(column.key())) {
            if ("SALARY_WEEKLY_RAW".equals(column.key())) {
                return compareLongs(
                        roundedDisplayedWeeklySalary(column.value(left)),
                        roundedDisplayedWeeklySalary(column.value(right)));
            }
            return compareLongs(sortableLong(column.value(left)), sortableLong(column.value(right)));
        }
        return display(column.value(left)).compareToIgnoreCase(display(column.value(right)));
    }

    private static int compareStaffColumn(StaffEntity left, StaffEntity right, StaffColumn column) {
        Object leftValue = column.value(left);
        Object rightValue = column.value(right);
        if (leftValue instanceof Number || rightValue instanceof Number) {
            double leftNumber = leftValue instanceof Number number ? number.doubleValue() : Double.NEGATIVE_INFINITY;
            double rightNumber = rightValue instanceof Number number ? number.doubleValue() : Double.NEGATIVE_INFINITY;
            return Double.compare(leftNumber, rightNumber);
        }
        return display(leftValue).compareToIgnoreCase(display(rightValue));
    }

    private static String bestStaffRoleLabel(StaffEntity staff) {
        return StaffRoleRatingCalculator.bestRating(staff)
                .map(StaffRoleRatingCalculator.RoleRating::label).orElse("-");
    }

    private static Double bestStaffRoleStars(StaffEntity staff) {
        return StaffRoleRatingCalculator.bestRating(staff)
                .map(StaffRoleRatingCalculator.RoleRating::stars).orElse(null);
    }

    private static String starsDisplay(double stars) {
        return String.format(Locale.ROOT, "%.1f ★", stars);
    }

    private static String roleAttributesDisplay(StaffRoleRatingCalculator.RoleRating role) {
        return role.attributes().stream()
                .map(attribute -> attribute.label() + " " + attribute.value() + " (" + attribute.quality() + ", ×" + attribute.weight() + ")")
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static Component roleAttributesComponent(StaffRoleRatingCalculator.RoleRating role) {
        Span attributes = new Span(roleAttributesDisplay(role));
        attributes.getStyle().set("white-space", "normal").set("line-height", "1.35");
        return attributes;
    }

    private static Long roundedDisplayedWeeklySalary(Object value) {
        Long pounds = sortableLong(value);
        return pounds == null ? null : roundDisplayedWeeklySalary(pounds);
    }

    private static long roundDisplayedWeeklySalary(long pounds) {
        if (pounds <= 0) {
            return 0;
        }
        long step;
        if (pounds < 500L) {
            step = 10L;
        } else if (pounds < 1_000L) {
            step = 50L;
        } else if (pounds < 10_000L) {
            step = 100L;
        } else if (pounds < 50_000L) {
            step = 500L;
        } else {
            step = 1_000L;
        }
        return Math.round(pounds / (double) step) * step;
    }

    private static long roundDisplayedWeeklySalaryCurrency(long amount) {
        long abs = Math.abs(amount);
        long step;
        if (abs < 500L) {
            step = 50L;
        } else if (abs < 1_000L) {
            step = 25L;
        } else if (abs < 10_000L) {
            step = 100L;
        } else if (abs < 50_000L) {
            step = 1_000L;
        } else {
            step = 5_000L;
        }
        return roundToNearest(amount, step);
    }

    private static long roundDisplayedCurrencyAmount(long amount) {
        long abs = Math.abs(amount);
        long step;
        if (abs < 25_000L) {
            step = 250L;
        } else if (abs < 100_000L) {
            step = 1_000L;
        } else if (abs < 1_000_000L) {
            step = 25_000L;
        } else if (abs < 10_000_000L) {
            step = 1_000_000L;
        } else {
            step = 1_000_000L;
        }
        return roundToNearest(amount, step);
    }

    private static long roundToNearest(long value, long step) {
        if (value == 0 || step <= 0) {
            return value;
        }
        return Math.round(value / (double) step) * step;
    }

    private static int compareClubColumn(ClubEntity left, ClubEntity right, String column) {
        if (NUMERIC_SORT_COLUMNS.contains(column)) {
            return compareLongs(sortableLong(clubColumnValue(left, column)), sortableLong(clubColumnValue(right, column)));
        }
        return display(clubColumnValue(left, column)).compareToIgnoreCase(display(clubColumnValue(right, column)));
    }

    private static int compareCompetitionColumn(CompetitionEntity left, CompetitionEntity right, String column) {
        if (NUMERIC_SORT_COLUMNS.contains(column)) {
            return compareLongs(sortableLong(competitionColumnValue(left, column)), sortableLong(competitionColumnValue(right, column)));
        }
        return display(competitionColumnValue(left, column)).compareToIgnoreCase(display(competitionColumnValue(right, column)));
    }

    private static int compareLongs(Long left, Long right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return 1;
        }
        if (right == null) {
            return -1;
        }
        return Long.compare(left, right);
    }

    private static Long sortableLong(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String nullSafeValue(String value) {
        return value == null ? "" : value;
    }

    private static String nullSafe(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }

    private static boolean sameText(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    private static String toColumnName(String fieldName) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < fieldName.length(); i++) {
            char ch = fieldName.charAt(i);
            if (Character.isUpperCase(ch)) {
                out.append('_').append(Character.toLowerCase(ch));
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    private static IntegerField intField(String label, Integer value, int min, int max) {
        IntegerField field = new IntegerField(label);
        field.setMin(min);
        field.setMax(max);
        field.setStep(1);
        field.setClearButtonVisible(true);
        field.setValue(value);
        return field;
    }

    private static ComboBox<String> comboBox(String label, List<String> items, String value) {
        ComboBox<String> comboBox = new ComboBox<>(label);
        comboBox.setItems(items);
        comboBox.setClearButtonVisible(true);
        comboBox.setAllowCustomValue(false);
        if (value != null && !value.isBlank()) {
            comboBox.setValue(value);
        }
        return comboBox;
    }

    private void createAttributeFields(Map<String, IntegerField> attributeFields, Div attributeLayout) {
        if (!attributeFields.isEmpty()) {
            return;
        }
        for (PlayerAttributeCatalog.AttributeCategory category : PlayerAttributeCatalog.filterCategories()) {
            VerticalLayout column = new VerticalLayout();
            column.setPadding(false);
            column.setSpacing(false);
            column.addClassName("attribute-filter-column");
            Span title = new Span(attributeFilterCategoryTitle(category.name()));
            title.getStyle()
                    .set("font-weight", "700")
                    .set("padding-bottom", "6px")
                    .set("border-bottom", "1px solid var(--lumo-contrast-20pct)")
                    .set("margin-bottom", "6px");
            column.add(title);
            for (PlayerAttributeCatalog.AttributeDefinition definition : category.attributes()) {
                String attributeColumn = definition.columnName();
                String key = category.name() + ":" + attributeColumn;
                IntegerField attribute = intField(definition.displayName(), playerFilter.attributeMinimums().getOrDefault(attributeColumn, 1), 1, 20);
                attribute.setWidthFull();
                attributeFields.put(key, attribute);
                column.add(attribute);
            }
            attributeLayout.add(column);
        }
    }

    private static boolean validPlayerFilter(
            IntegerField currentRepMin,
            IntegerField currentRepMax,
            IntegerField homeRepMin,
            IntegerField homeRepMax,
            IntegerField worldRepMin,
            IntegerField worldRepMax,
            IntegerField caMin,
            IntegerField caMax,
            IntegerField paMin,
            IntegerField paMax,
            IntegerField heightMin,
            IntegerField heightMax,
            Map<String, IntegerField> attributeFields) {
        for (IntegerField field : List.of(currentRepMin, currentRepMax, homeRepMin, homeRepMax, worldRepMin, worldRepMax)) {
            if (!validIntegerField(field, 1, 10000)) {
                return false;
            }
        }
        for (IntegerField field : List.of(caMin, caMax, paMin, paMax)) {
            if (!validIntegerField(field, 1, 200)) {
                return false;
            }
        }
        for (IntegerField field : List.of(heightMin, heightMax)) {
            if (!validIntegerField(field, 100, 230)) {
                return false;
            }
        }
        for (IntegerField field : attributeFields.values()) {
            if (!validIntegerField(field, 1, 20)) {
                return false;
            }
        }
        return validRange("Current reputation", defaultInt(currentRepMin.getValue(), 1), currentRepMax.getValue())
                && validRange("Home reputation", defaultInt(homeRepMin.getValue(), 1), homeRepMax.getValue())
                && validRange("World reputation", defaultInt(worldRepMin.getValue(), 1), worldRepMax.getValue())
                && validRange("CA", defaultInt(caMin.getValue(), 1), caMax.getValue())
                && validRange("PA", defaultInt(paMin.getValue(), 1), paMax.getValue())
                && validRange("Height", heightMin.getValue(), heightMax.getValue());
    }

    private static boolean validIntegerField(IntegerField field, int min, int max) {
        Integer value = field.getValue();
        if (value == null) {
            return true;
        }
        if (value < min || value > max) {
            Notification.show(field.getLabel() + " must be between " + min + " and " + max, 5000, Notification.Position.TOP_CENTER);
            return false;
        }
        return true;
    }

    private static boolean validRange(String label, Integer min, Integer max) {
        if (min != null && max != null && min > max) {
            Notification.show(label + " min must be less than or equal to max", 5000, Notification.Position.TOP_CENTER);
            return false;
        }
        return true;
    }

    private static boolean validRange(String label, Long min, Long max) {
        if (min != null && max != null && min > max) {
            Notification.show(label + " min must be less than or equal to max", 5000, Notification.Position.TOP_CENTER);
            return false;
        }
        return true;
    }

    private static List<String> distinctColumnValues(List<ClubEntity> rows, String column) {
        return rows.stream()
                .map(row -> display(clubColumnValue(row, column)))
                .filter(value -> !value.isBlank())
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private static List<String> distinctStaffValues(List<StaffEntity> rows, String key) {
        return rows.stream().map(row -> display(row.value(key))).filter(value -> !value.isBlank())
                .distinct().sorted(String.CASE_INSENSITIVE_ORDER).toList();
    }

    private static Object clubColumnValue(ClubEntity club, String column) {
        return switch (column) {
            case "NAME" -> club.getName();
            case "UNIQUE_ID" -> club.getUniqueId();
            case "COMPETITION" -> club.getCompetition();
            case "NATION" -> club.getNation();
            case "REPUTATION" -> club.getReputation();
            case "TRAINING_FACILITIES" -> club.getTrainingFacilities();
            case "YOUTH_FACILITIES" -> club.getYouthFacilities();
            case "YOUTH_COACHING" -> club.getYouthCoaching();
            case "YOUTH_RECRUITMENT" -> club.getYouthRecruitment();
            case "CORPORATE_FACILITIES" -> club.getCorporateFacilities();
            case "BALANCE" -> club.getBalance();
            case "TRANSFER_BUDGET" -> club.getTransferBudget();
            case "PAYROLL_BUDGET" -> club.getPayrollBudget();
            case "CURRENT_WAGES_INCLUDING_BONUSES" -> club.getCurrentWagesIncludingBonuses();
            default -> null;
        };
    }

    private static Object competitionColumnValue(CompetitionEntity competition, String column) {
        return switch (column) {
            case "NAME" -> competition.getName();
            case "NATION" -> competition.getNation();
            case "REPUTATION" -> competition.getReputation();
            case "GENDER" -> competition.getGender();
            default -> null;
        };
    }

    private static Integer defaultInt(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    private static Map<String, Integer> selectedPositionMinimums(Map<String, PositionLevel> selectedPositions) {
        Map<String, Integer> out = new LinkedHashMap<>();
        selectedPositions.forEach((column, level) -> {
            if (level.minimum > 1) {
                out.put(column, level.minimum);
            }
        });
        return out;
    }

    private static Map<String, Integer> selectedAttributeMinimums(Map<String, IntegerField> attributeFields) {
        Map<String, Integer> out = new LinkedHashMap<>();
        attributeFields.forEach((key, field) -> {
            Integer value = defaultInt(field.getValue(), 1);
            if (value != null && value > 1) {
                String column = key.contains(":") ? key.substring(key.indexOf(':') + 1) : key;
                out.merge(column, value, Math::max);
            }
        });
        return out;
    }

    private static String positionLabel(String fieldName, PositionLevel level) {
        return displayName(fieldName) + " - " + level.label;
    }

    private static String filterPositionLabel(String shortName, PositionLevel level) {
        return shortName + "\n" + level.label;
    }

    private static String displayName(String fieldName) {
        return toColumnName(fieldName).replace('_', ' ');
    }

    private static String attributeFilterCategoryTitle(String categoryName) {
        if (PlayerAttributeCatalog.GOALKEEPING.equals(categoryName)) {
            return "Goalkeeper";
        }
        if ("Hidden Attributes".equals(categoryName)) {
            return "Hidden";
        }
        return categoryName;
    }

    private static void applyPositionColor(Button button, PositionLevel level) {
        button.getStyle()
                .set("background", level.color)
                .set("color", level.textColor)
                .set("border", "1px solid var(--lumo-contrast-20pct)");
    }

    private record PlayerColumn(String key, String header, Function<PlayerEntity, Object> valueProvider) {
        private Object value(PlayerEntity player) {
            return valueProvider.apply(player);
        }
    }

    private record StaffColumn(String key, String header, Function<StaffEntity, Object> valueProvider) {
        private Object value(StaffEntity staff) { return valueProvider.apply(staff); }
    }

    private record GridColumn(String key, String header) {
    }

    record DetailField(String label, Object value) {
    }

    record OppositionProfile(String label, double rating) {
    }

    private record PositionTile(String shortName, String fullName, Object value) {
    }

    private enum PositionLevel {
        CANNOT("Cannot play", 1, "#e5e7eb", "#111827"),
        CAN("Can play", 5, "#dc2626", "#ffffff"),
        COMPETENT("Is competent at", 9, "#f97316", "#111827"),
        ACCOMPLISHED("Is accomplished at", 15, "#fde047", "#111827"),
        NATURAL("Is natural at", 18, "#16a34a", "#ffffff");

        private final String label;
        private final int minimum;
        private final String color;
        private final String textColor;

        PositionLevel(String label, int minimum, String color, String textColor) {
            this.label = label;
            this.minimum = minimum;
            this.color = color;
            this.textColor = textColor;
        }

        private PositionLevel next() {
            PositionLevel[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        private static PositionLevel fromMinimum(Integer minimum) {
            if (minimum == null || minimum <= 1) {
                return CANNOT;
            }
            for (PositionLevel level : values()) {
                if (level.minimum == minimum) {
                    return level;
                }
            }
            return CANNOT;
        }

        private static PositionLevel fromScore(Object scoreValue) {
            Long score = sortableLong(scoreValue);
            if (score == null || score <= 4) {
                return CANNOT;
            }
            if (score <= 8) {
                return CAN;
            }
            if (score <= 14) {
                return COMPETENT;
            }
            if (score <= 17) {
                return ACCOMPLISHED;
            }
            return NATURAL;
        }
    }

    static final class LongField {
        private final com.vaadin.flow.component.textfield.NumberField field;

        LongField(String label, Long value) {
            field = new com.vaadin.flow.component.textfield.NumberField(label);
            field.setMin(0);
            field.setStep(1000);
            field.setClearButtonVisible(true);
            field.setValue(value == null ? null : value.doubleValue());
        }

        NumberField field() {
            return field;
        }

        Long value() {
            return field.getValue() == null ? null : field.getValue().longValue();
        }
    }
}
