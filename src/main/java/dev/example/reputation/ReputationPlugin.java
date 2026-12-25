package dev.example.reputation;

import dev.example.reputation.api.ReputationApi;
import dev.example.reputation.command.ReputationCommand;
import dev.example.reputation.command.ReputationTabCompleter;
import dev.example.reputation.config.ConfigLoader;
import dev.example.reputation.domain.ReputationSettings;
import dev.example.reputation.domain.SchedulingSettings;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.listener.Amends;
import dev.example.reputation.listener.CombatCaptureListener;
import dev.example.reputation.listener.ContainerTheftListener;
import dev.example.reputation.listener.ExplorationCapture;
import dev.example.reputation.listener.RescueCaptureListener;
import dev.example.reputation.listener.TheftCaptureListener;
import dev.example.reputation.listener.TradeCaptureListener;
import dev.example.reputation.listener.VillagerAggressionListener;
import dev.example.reputation.listener.ContainerOwners;
import dev.example.reputation.listener.HopperTheftListener;
import dev.example.reputation.listener.SettlementLocator;
import dev.example.reputation.listener.StandingNotifier;
import dev.example.reputation.listener.VillagerHomeListener;
import dev.example.reputation.listener.VillagerPriceListener;
import dev.example.reputation.listener.VillagerTrustListener;
import dev.example.reputation.listener.WantedPlayers;
import dev.example.reputation.schedule.DecayTask;
import dev.example.reputation.schedule.GolemGuardTask;
import dev.example.reputation.schedule.PersistenceFlushTask;
import dev.example.reputation.service.BountyBook;
import dev.example.reputation.service.DailyLimiter;
import dev.example.reputation.service.HistoryService;
import dev.example.reputation.service.ReputationLedger;
import dev.example.reputation.service.ReputationService;
import dev.example.reputation.service.VisitTracker;
import dev.example.reputation.storage.H2ReputationRepository;
import dev.example.reputation.storage.ReputationRepository;
import dev.example.reputation.storage.StorageThread;
import dev.example.reputation.worldcore.WorldLink;
import dev.example.reputation.worldcore.SettlementHost;
import dev.example.worldcore.api.Attackers;
import dev.example.worldcore.api.ConfigException;
import dev.example.worldcore.api.ConfigFile;
import dev.example.worldcore.api.StorageException;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

public final class ReputationPlugin extends JavaPlugin {

    private static final long GOLEM_INTERVAL_TICKS = 40;
    private static final long WANTED_INTERVAL_TICKS = 600;
    private static final long SHUTDOWN_WAIT_SECONDS = 30;

    private ReputationService service;
    private final VisitTracker visits = new VisitTracker();
    private ReputationRepository repository;
    private StorageThread storage;
    private ReputationSettings settings;
    private SettlementLocator locator;
    private ContainerOwners containers;
    private final Amends amends = new Amends(this);
    private final BountyBook bounties = new BountyBook();
    private final WantedPlayers wanted = new WantedPlayers(this);
    private final SettlementHost settlementHost = new PluginSettlements();
    private WorldLink worldLink;
    private ExplorationCapture explorationCapture;
    private final DailyLimiter limiter = new DailyLimiter();
    private BukkitTask decayTask;
    private BukkitTask flushTask;
    private final DecayTask decayRunner = new DecayTask(this);
    private PersistenceFlushTask flushRunner;

    @Override
    public void onEnable() {
        try {
            worldLink = WorldLink.connect(this, settlementHost);
        } catch (IllegalStateException e) {
            getLogger().severe(e.getMessage() + " Disabling " + getName() + ".");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        try {
            ConfigFile.Loaded<ReputationSettings> loaded = loadSettings();
            loaded.warnings().forEach(warning -> getLogger().warning("config.yml: " + warning));
            settings = loaded.settings();
        } catch (ConfigException e) {
            e.errors().forEach(error -> getLogger().severe("config.yml: " + error));
            getLogger().severe("Fix config.yml and restart. Reputation is disabled.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        ReputationLedger ledger = new ReputationLedger();
        HistoryService history = new HistoryService();
        service = new ReputationService(settings.categories(), worldLink.settlements(), ledger, history);
        locator = new SettlementLocator(this);
        containers = new ContainerOwners(this);

        try {
            Path folder = getDataFolder().toPath().resolve("data");
            Files.createDirectories(folder);
            repository = new H2ReputationRepository(folder.resolve("reputation"));
            // Blocking reads/writes are acceptable here: this runs once, before any
            // listener or command can touch the main thread.
            ledger.load(repository.loadLedgerEntries());
            service.updateRules(settings.standing(), settings.scoreLimit());
            visits.load(repository.loadVisits());
            bounties.load(repository.loadBounties());
            amends.book().load(repository.loadAmends(System.currentTimeMillis()));
            limiter.load(repository.loadDailyCounts(), System.currentTimeMillis());
            repository.saveCategories(settings.categories().all());
        } catch (StorageException | IOException e) {
            getLogger().severe("Could not start storage: " + e.getMessage());
            if (repository != null) {
                repository.close();
                repository = null;
            }
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        storage = new StorageThread(getLogger());
        flushRunner = new PersistenceFlushTask(service, visits, limiter, amends.book(), bounties, repository,
                storage, getLogger());
        worldLink.includeInBackup(this, file -> {
            CompletableFuture<Void> done = new CompletableFuture<>();
            backUp(file, done);
            return done;
        });

        PluginCommand command = getCommand("reputation");
        if (command != null) {
            command.setExecutor(new ReputationCommand(this));
            command.setTabCompleter(new ReputationTabCompleter(this));
        }

        getServer().getPluginManager().registerEvents(new CombatCaptureListener(this), this);
        getServer().getPluginManager().registerEvents(new TheftCaptureListener(this), this);
        getServer().getPluginManager().registerEvents(new ContainerTheftListener(this), this);
        getServer().getPluginManager().registerEvents(new VillagerAggressionListener(this), this);
        explorationCapture = new ExplorationCapture(this);
        getServer().getPluginManager().registerEvents(new RescueCaptureListener(this), this);
        getServer().getPluginManager().registerEvents(new TradeCaptureListener(this), this);
        getServer().getPluginManager().registerEvents(new VillagerTrustListener(this), this);

        getServer().getPluginManager().registerEvents(new VillagerHomeListener(locator), this);
        getServer().getPluginManager().registerEvents(new VillagerPriceListener(this), this);
        getServer().getPluginManager().registerEvents(new HopperTheftListener(this), this);
        getServer().getPluginManager().registerEvents(containers, this);
        getServer().getPluginManager().registerEvents(amends, this);
        wanted.reset();
        getServer().getScheduler().runTaskTimer(this, this::refreshSidebars, 20L, 40L);
        getServer().getScheduler().runTaskTimer(this, wanted, WANTED_INTERVAL_TICKS, WANTED_INTERVAL_TICKS);
        service.observe(new StandingNotifier(this));

        locator.claimLoadedResidents();
        scheduleTasks(settings.scheduling());
        getServer().getScheduler().runTaskTimer(this, new GolemGuardTask(this), GOLEM_INTERVAL_TICKS,
                GOLEM_INTERVAL_TICKS);
        getServer().getServicesManager().register(ReputationApi.class, new PluginApi(this), this,
                ServicePriority.Normal);

        getLogger().info("Reputation enabled. Tracking " + service.categories().size()
                + " categor(y/ies) and " + service.settlements().all().size() + " settlement(s).");
    }

    /** (Re)starts the periodic tasks; the runnables are reused so they keep their progress. */
    private void scheduleTasks(SchedulingSettings scheduling) {
        long decayIntervalTicks = scheduling.decayIntervalSeconds() * 20L;
        long flushIntervalTicks = scheduling.flushIntervalSeconds() * 20L;
        if (decayTask != null) {
            decayTask.cancel();
        }
        if (flushTask != null) {
            flushTask.cancel();
        }
        decayTask = getServer().getScheduler().runTaskTimer(this, decayRunner, decayIntervalTicks,
                decayIntervalTicks);
        flushTask = getServer().getScheduler().runTaskTimer(this, flushRunner,
                flushIntervalTicks, flushIntervalTicks);
    }

    @Override
    public void onDisable() {
        if (worldLink != null) {
            worldLink.close();
        }
        if (decayTask != null) {
            decayTask.cancel();
        }
        if (flushTask != null) {
            flushTask.cancel();
        }
        if (storage != null) {
            if (!storage.finish(SHUTDOWN_WAIT_SECONDS)) {
                getLogger().warning("The database is still busy; recent reputation changes may be lost.");
            }
            // Separately, so that one failing doesn't cost the others.
            finalSave("recent reputation changes", () -> repository.saveChanges(flushRunner.collect()));
            finalSave("bounties", () -> repository.saveBounties(bounties.all()));
            finalSave("the list of categories", () -> repository.saveCategories(service.categories().all()));
        }
        if (repository != null) {
            repository.close();
        }
    }

    private interface Save {
        void run() throws StorageException;
    }

    private void finalSave(String what, Save save) {
        try {
            save.run();
        } catch (StorageException e) {
            getLogger().severe("Could not save " + what + " at shutdown: " + e.getMessage());
        }
    }

    public ReputationService service() {
        return service;
    }

    private ConfigFile.Loaded<ReputationSettings> loadSettings() throws ConfigException {
        return ConfigFile.load(this, ConfigLoader::example, ConfigLoader::load);
    }

    private void backUp(Path file, CompletableFuture<Void> done) {
        if (!flushRunner.backUpTo(file, done)) {
            getServer().getScheduler().runTask(this, () -> backUp(file, done));
        }
    }

    public BountyBook bounties() {
        return bounties;
    }

    public WantedPlayers wanted() {
        return wanted;
    }

    /** Saves right away rather than with the next flush: these are players' emeralds. */
    public void saveBounties() {
        flushRunner.saveBounties();
    }

    public Attackers attackers() {
        return worldLink.attackers();
    }

    public Amends amends() {
        return amends;
    }

    public ContainerOwners containers() {
        return containers;
    }

    public SettlementLocator locator() {
        return locator;
    }

    public DailyLimiter limiter() {
        return limiter;
    }

    public VisitTracker visits() {
        return visits;
    }

    public ReputationRepository repository() {
        return repository;
    }

    /** The link to WorldCore. Never null once the plugin has enabled. */
    public WorldLink worldLink() {
        return worldLink;
    }

    public StorageThread storage() {
        return storage;
    }

    public ReputationSettings settings() {
        return settings;
    }

    /**
     * Reads config.yml again and applies it.
     *
     * @return what the admin should know
     * @throws ConfigException if the file can't be used; the previous settings then stay in use
     */
    public List<String> reloadSettings() throws ConfigException {
        ConfigFile.Loaded<ReputationSettings> loaded = loadSettings();
        ReputationSettings fresh = loaded.settings();
        service.updateCategories(fresh.categories());
        service.updateRules(fresh.standing(), fresh.scoreLimit());
        SchedulingSettings previous = settings.scheduling();
        settings = fresh;
        wanted.reset();
        if (!fresh.scheduling().equals(previous)) {
            scheduleTasks(fresh.scheduling());
        }
        storage.submit(() -> {
            try {
                repository.saveCategories(fresh.categories().all());
            } catch (StorageException e) {
                getLogger().warning(e.getMessage() + ". Will be saved at shutdown.");
            }
        });
        return loaded.warnings();
    }

    private void refreshSidebars() {
        long now = System.currentTimeMillis();
        for (Player player : getServer().getOnlinePlayers()) {
            UUID id = player.getUniqueId();
            if (!settings.sidebar() || !player.hasPermission("reputation.view")) {
                worldLink.updateSidebar(id, List.of());
                continue;
            }
            worldLink.updateSidebar(id, locator().at(player.getLocation()).map(settlement -> {
                StandingTier tier = service.tier(id, settlement.id(), now);
                int score = service.standing(id, settlement.id(), now);
                return List.<Component>of(Component.text(
                        tier.displayName() + " (" + score + ")", StandingNotifier.color(tier)));
            }).orElse(List.of()));
        }
    }

    /** What the WorldCore link needs from this plugin. */
    private final class PluginSettlements implements SettlementHost {

        @Override
        public void runNextTick(Runnable task) {
            getServer().getScheduler().runTask(ReputationPlugin.this, task);
        }

        @Override
        public Optional<Location> locationOf(UUID player) {
            Player online = getServer().getPlayer(player);
            return online == null ? Optional.empty() : Optional.of(online.getLocation());
        }

        @Override
        public void playerArrived(UUID player) {
            Player online = getServer().getPlayer(player);
            if (online == null) {
                return; // left again within the tick
            }
            if (explorationCapture != null) {
                explorationCapture.visit(online, online.getLocation());
            }
        }

        @Override
        public Optional<Component> standingLine(UUID player, String settlementId) {
            if (settings == null || service == null || !settings.standing().announce()
                    || !service.settlements().contains(settlementId)) {
                return Optional.empty();
            }
            StandingTier tier = service.tier(player, settlementId, System.currentTimeMillis());
            return Optional.of(Component.text(tier.displayName(), StandingNotifier.color(tier)));
        }

        @Override
        public void claimResidents() {
            if (locator != null) {
                locator.claimLoadedResidents();
            }
        }

        @Override
        public Logger logger() {
            return getLogger();
        }
    }
}
