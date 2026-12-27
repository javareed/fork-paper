package dev.javareed.fork.stream;

import dev.javareed.fork.ChunkPos;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

final class RowTickets {
    private final Plugin plugin;
    private final Method handle, scheduler, add, remove;
    private final Field holders;
    private final Object type;
    private final int level;
    private boolean failed;

    static RowTickets open(Plugin plugin) {
        try {
            return new RowTickets(plugin);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            plugin.getLogger().warning("Can't keep chunks loaded on foot: " + e);
            return null;
        }
    }

    private RowTickets(Plugin plugin) throws ReflectiveOperationException {
        this.plugin = plugin;
        var world = Class.forName("org.bukkit.craftbukkit.CraftWorld");
        handle = world.getMethod("getHandle");
        scheduler = handle.getReturnType().getMethod("moonrise$getChunkTaskScheduler");
        holders = scheduler.getReturnType().getField("chunkHolderManager");

        // a bukkit ticket also ticks entities and loads two extra rows
        var tickets = Class.forName("net.minecraft.server.level.TicketType");
        type = tickets.getField("PLUGIN_TICKET").get(null);
        level =
                Class.forName("net.minecraft.server.level.ChunkLevel")
                        .getField("FULL_CHUNK_LEVEL")
                        .getInt(null);
        Class<?>[] params = {tickets, int.class, int.class, int.class, Object.class};
        add = holders.getType().getMethod("addTicketAtLevel", params);
        remove = holders.getType().getMethod("removeTicketAtLevel", params);
    }

    boolean hold(World world, ChunkPos pos) {
        return !failed && plugin.isEnabled() && change(add, world, pos);
    }

    void release(World world, ChunkPos pos) {
        change(remove, world, pos);
    }

    private boolean change(Method operation, World world, ChunkPos pos) {
        try {
            Object manager = holders.get(scheduler.invoke(handle.invoke(world)));
            return (boolean) operation.invoke(manager, type, pos.x(), pos.z(), level, plugin);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            if (!failed)
                plugin.getLogger().warning("Couldn't update the chunk ticket at " + pos + ": " + e);
            failed = true;
            return false;
        }
    }
}
