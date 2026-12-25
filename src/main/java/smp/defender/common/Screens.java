package smp.defender.common;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.plugin.java.JavaPlugin;

/** Opens chests that the texture pack draws over, and hides the player's own items while one is open. Each plugin has its own. */
public final class Screens implements Listener {
    private final JavaPlugin plugin;
    /** Players who have a screen of this plugin open. Read from network threads too. */
    private final Set<UUID> watching = ConcurrentHashMap.newKeySet();
    private Runnable stopHiding;

    public Screens(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        if (plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
            try { stopHiding = HideItems.start(watching); }
            catch (RuntimeException | LinkageError ex) { plugin.getLogger().warning("Items will stay visible behind the screens: " + ex); }
        }
    }

    public void show(Player p, Inventory inv) {
        watching.add(p.getUniqueId());
        if (p.openInventory(inv) == null) showItems(p);
    }

    public void close() {
        for (Player p : plugin.getServer().getOnlinePlayers())
            if (isOpen(p)) { p.closeInventory(); showItems(p); }
        if (stopHiding != null) stopHiding.run();
    }

    public static void click(Player p) { p.playSound(p, "stalin:radio.button", SoundCategory.PLAYERS, 0.6f, 1f); }

    private static boolean isOpen(Player p) { return p.getOpenInventory().getTopInventory().getHolder(false) instanceof ScreenHolder; }

    /** Stops hiding the player's items and sends them the real ones again. */
    private void showItems(Player p) {
        if (watching.remove(p.getUniqueId())) p.updateInventory();
    }

    @EventHandler public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof ScreenHolder) || !(e.getPlayer() instanceof Player p) || !plugin.isEnabled()) return;
        plugin.getServer().getScheduler().runTask(plugin, () -> { if (!isOpen(p)) showItems(p); });
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { watching.remove(e.getPlayer().getUniqueId()); }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder(false) instanceof ScreenHolder) e.setCancelled(true);
    }
}
