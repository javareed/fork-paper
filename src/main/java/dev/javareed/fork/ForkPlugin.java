package dev.javareed.fork;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import dev.javareed.fork.api.Fork;
import dev.javareed.fork.api.Status;
import dev.javareed.fork.api.Status.Phase;
import dev.javareed.fork.generation.Generation;
import dev.javareed.fork.stream.Streaming;
import java.io.File;
import java.io.IOException;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Marker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class ForkPlugin extends JavaPlugin implements Listener {
    private final Metrics metrics = new Metrics(System.nanoTime());
    private final ChunkRequests requests = new ChunkRequests();
    private Generation generation;
    private Throttle throttle;
    private Settings settings;
    private int tick;
    private Streaming streaming;
    private WorkerBudget workers;
    private WorkerBudget io;
    private boolean pressureSeen;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        var file = new File(getDataFolder(), "messages.yml");
        if (!file.exists()) saveResource("messages.yml", false);
        var messages = YamlConfiguration.loadConfiguration(file);
        settings = Settings.read(getConfig());
        throttle = new Throttle(settings.limit());
        try {
            generation =
                    new Generation(
                            requests,
                            getLogger(),
                            getDataFolder().toPath().resolve("generation"),
                            settings.limit());
        } catch (IOException ex) {
            getLogger().log(Level.SEVERE, "Resolve the saved job before starting Fork", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (getConfig().getBoolean("adaptive-workers", true))
            workers = WorkerBudget.open(getLogger(), WorkerBudget.Kind.GENERATION);
        if (getConfig().getBoolean("adaptive-io", true))
            io = WorkerBudget.open(getLogger(), WorkerBudget.Kind.IO);
        if (settings.warmEntityTypes()) warmEntityTypes();
        streaming = new Streaming(this, requests, settings.routes(), this::status);
        getServer().getPluginManager().registerEvents(streaming, this);
        getServer()
                .getServicesManager()
                .register(Fork.class, streaming, this, ServicePriority.Normal);
        getCommand("fork").setExecutor(new ForkCommand(settings, generation, streaming, messages));
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, this::dispatch, 1, 1);
    }

    private void warmEntityTypes() {
        var worlds = getServer().getWorlds();
        if (worlds.isEmpty()) return;
        var world = worlds.getFirst();
        long start = System.nanoTime();
        try {
            world.createEntity(world.getSpawnLocation(), Marker.class);
            long millis = (System.nanoTime() - start) / 1_000_000;
            if (millis >= 50) getLogger().info("Initialized entity types in " + millis + " ms");
        } catch (IllegalArgumentException | UnsupportedOperationException ex) {
            getLogger().log(Level.WARNING, "Couldn't initialize entity types ahead of time", ex);
        }
    }

    @EventHandler
    public void onTick(ServerTickEndEvent event) {
        metrics.tick(event.getTickDuration(), System.nanoTime(), requests.completed());
        var heap = Runtime.getRuntime();
        boolean pressure = heap.totalMemory() - heap.freeMemory() > heap.maxMemory() * .93;
        throttle.observe(event.getTickDuration(), generation.budget(settings.budget()), pressure);
        pressureSeen |= throttle.sustainedPressure();
    }

    private void dispatch() {
        requests.beginTick(settings.starts(), settings.micros());
        streaming.tick(++tick, throttle.limit());
        boolean online = !getServer().getOnlinePlayers().isEmpty();
        if (online && tick % 4 == 0) {
            if (workers != null) workers.sample();
            if (io != null) io.sample();
        }
        if (tick % 20 == 0) {
            if (workers != null) workers.update(!online && generation.running(), pressureSeen);
            if (io != null) io.update(false, pressureSeen);
            pressureSeen = false;
        }
        generation.tick(tick, throttle.background(online, settings.onlineLimit()), online);
    }

    private Status status() {
        var job = generation.current();
        var phase = Phase.IDLE;
        String name = "";
        if (job != null) {
            var world = Bukkit.getWorld(job.world());
            name = world == null ? job.world().toString() : world.getName();
            if (job.paused()) phase = Phase.PAUSED;
            else if (world == null) phase = Phase.WAITING_FOR_WORLD;
            else if (job.idleOnly() && !getServer().getOnlinePlayers().isEmpty())
                phase = Phase.WAITING_FOR_PLAYERS;
            else if (throttle.limit() == 0) phase = Phase.COOLING;
            else phase = Phase.RUNNING;
        }
        return new Status(
                name,
                phase,
                job == null ? 0 : job.cursor(),
                job == null ? 0 : job.area().size(),
                requests.active(),
                throttle.background(
                        !getServer().getOnlinePlayers().isEmpty(), settings.onlineLimit()),
                generation.budget(settings.budget()),
                metrics.rate(),
                metrics.p95());
    }

    @Override
    public void onDisable() {
        if (workers != null) workers.close();
        if (io != null) io.close();
        if (streaming != null) streaming.close();
        if (generation != null) generation.close();
        requests.close();
    }
}
