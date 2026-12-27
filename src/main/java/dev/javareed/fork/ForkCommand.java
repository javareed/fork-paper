package dev.javareed.fork;

import static net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed;

import dev.javareed.fork.api.Fork;
import dev.javareed.fork.generation.Area;
import dev.javareed.fork.generation.Generation;
import dev.javareed.fork.generation.Job;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;

final class ForkCommand implements TabExecutor {
    private final Fork fork;
    private final Settings settings;
    private final Generation generation;

    private final YamlConfiguration messages;

    ForkCommand(Settings settings, Generation generation, Fork fork, YamlConfiguration messages) {
        this.fork = fork;
        this.settings = settings;
        this.generation = generation;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) status(sender);
        else if (args.length >= 2 && args[0].equalsIgnoreCase("generate")) {
            switch (args[1].toLowerCase(Locale.ROOT)) {
                case "pause" -> reply(sender, generation.pause(true) ? "paused" : "unchanged");
                case "resume" -> reply(sender, generation.pause(false) ? "resumed" : "unchanged");
                case "cancel" -> reply(sender, generation.cancel() ? "cancelled" : "unchanged");
                default -> generate(sender, args);
            }
        } else reply(sender, "help");
        return true;
    }

    private void generate(CommandSender sender, String[] args) {
        var world = Bukkit.getWorld(args[1]);
        if (world == null) {
            reply(sender, "missing", unparsed("world", args[1]));
            return;
        }
        Job job;
        try {
            int x = 0, z = 0, radius = 0, budget = settings.budget();
            boolean idle = false;
            for (int i = 2; i < args.length; i++) {
                switch (args[i]) {
                    case "--radius" -> radius = Integer.parseInt(args[++i]);
                    case "--center" -> {
                        x = Integer.parseInt(args[++i]);
                        z = Integer.parseInt(args[++i]);
                    }
                    case "--budget" -> budget = Integer.parseInt(args[++i].replaceFirst("ms$", ""));
                    case "--idle-only" -> idle = true;
                    default -> throw new IllegalArgumentException();
                }
            }
            job =
                    new Job(
                            world.getUID(),
                            Area.around(x, z, radius, settings.stripWidth()),
                            idle,
                            budget,
                            0,
                            false);
        } catch (IllegalArgumentException | IndexOutOfBoundsException error) {
            reply(sender, "help");
            return;
        }
        if (!generation.start(job)) reply(sender, "conflict");
        else
            reply(
                    sender,
                    "start",
                    unparsed("world", world.getName()),
                    unparsed("count", Long.toString(job.area().size())));
    }

    private void status(CommandSender sender) {
        var status = fork.status();
        var pending = unparsed("pending", Integer.toString(status.pending()));
        if (status.total() == 0) reply(sender, "idle", pending);
        else {
            String key = "phase." + status.phase().name().toLowerCase(Locale.ROOT);
            reply(
                    sender,
                    "status",
                    pending,
                    unparsed("world", status.world()),
                    unparsed("state", messages.getString(key, key)),
                    unparsed("progress", status.completed() + " / " + status.total()),
                    unparsed("limit", Integer.toString(status.limit())));
        }
        reply(
                sender,
                "timing",
                unparsed("rate", String.format(Locale.ROOT, "%.1f", status.chunksPerSecond())),
                unparsed("p95", String.format(Locale.ROOT, "%.2f", status.p95Millis())),
                unparsed("budget", Integer.toString(status.budgetMs())));
    }

    private void reply(CommandSender sender, String key, TagResolver... fields) {
        sender.sendMessage(
                MiniMessage.miniMessage().deserialize(messages.getString(key, key), fields));
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String label, String[] args) {
        List<String> options;
        if (args.length == 1) options = List.of("generate", "status");
        else if (!args[0].equalsIgnoreCase("generate")) return List.of();
        else if (args.length == 2)
            options =
                    generation.current() == null
                            ? Bukkit.getWorlds().stream().map(World::getName).toList()
                            : List.of("pause", "resume", "cancel");
        else options = List.of("--radius", "--center", "--budget", "--idle-only");
        var used = Arrays.asList(args);
        var prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(s -> !used.contains(s) && s.toLowerCase(Locale.ROOT).startsWith(prefix))
                .toList();
    }
}
