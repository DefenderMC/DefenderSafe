package smp.defender.common;

import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

/** /recipes: every recipe made with Keys, from all of these plugins together. Whichever plugin answers the command shows them all. */
public final class Recipes implements Listener {
    private static final int[] CORNERS = {0, 5, 27, 32};
    /** What each part is for, shown under its name. */
    private static final Map<Material, String> JOBS = Map.ofEntries(
        Map.entry(Material.IRON_INGOT, "The case"), Map.entry(Material.IRON_NUGGET, "The case"), Map.entry(Material.REDSTONE, "The power"),
        Map.entry(Material.NOTE_BLOCK, "The speaker"), Map.entry(Material.GLASS, "The screen"), Map.entry(Material.JUKEBOX, "Plays the songs"),
        Map.entry(Material.DISPENSER, "Spits the page out"), Map.entry(Material.LIGHTNING_ROD, "The antenna"), Map.entry(Material.CYAN_DYE, "Green dye + blue dye"),
        Map.entry(Material.MAGENTA_DYE, "From alliums and lilacs"), Map.entry(Material.INK_SAC, "Black, from squids"), Map.entry(Material.YELLOW_DYE, "From dandelions and sunflowers"),
        Map.entry(Material.IRON_BLOCK, "The walls"), Map.entry(Material.OBSIDIAN, "Stops explosions"), Map.entry(Material.COMPARATOR, "Checks the PIN"), Map.entry(Material.REDSTONE_BLOCK, "The power"),
        Map.entry(Material.DIAMOND, "The drill head"), Map.entry(Material.BLAZE_ROD, "The heat"), Map.entry(Material.NETHERITE_INGOT, "The tip"));

    private static final class Holder implements InventoryHolder {
        final int page; Inventory inv;
        Holder(int page) { this.page = page; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final JavaPlugin plugin;

    public Recipes(JavaPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private List<ShapedRecipe> all() {
        List<ShapedRecipe> found = new ArrayList<>();
        for (Iterator<Recipe> i = plugin.getServer().recipeIterator(); i.hasNext(); )
            if (i.next() instanceof ShapedRecipe r && r.getKey().getNamespace().equals(Keys.SPACE)) found.add(r);
        found.sort(Comparator.comparing(r -> r.getKey().getKey()));
        return found;
    }

    public void open(Player p, int page) {
        List<ShapedRecipe> all = all();
        int pages = Math.max(1, (all.size() + CORNERS.length - 1) / CORNERS.length), at = Math.floorMod(page, pages);
        Holder h = new Holder(at);
        h.inv = plugin.getServer().createInventory(h, 54, Component.text("Recipes " + (at + 1) + " of " + pages));
        for (int i = 0; i < CORNERS.length && at * CORNERS.length + i < all.size(); i++) put(h.inv, CORNERS[i], all.get(at * CORNERS.length + i));
        if (pages > 1) {
            ItemStack arrow = new ItemStack(Material.ARROW);
            ItemMeta m = arrow.getItemMeta();
            m.itemName(Component.text("More recipes", NamedTextColor.GOLD));
            arrow.setItemMeta(m);
            h.inv.setItem(53, arrow);
        }
        p.openInventory(h.inv);
    }

    private static void put(Inventory inv, int corner, ShapedRecipe r) {
        String[] rows = r.getShape();
        for (int y = 0; y < rows.length; y++) for (int x = 0; x < rows[y].length(); x++) {
            if (!(r.getChoiceMap().get(rows[y].charAt(x)) instanceof RecipeChoice.MaterialChoice c)) continue;
            ItemStack item = new ItemStack(c.getChoices().getFirst());
            String job = JOBS.get(item.getType());
            if (job != null) {
                ItemMeta m = item.getItemMeta();
                m.lore(List.of(Component.text(job, NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false)));
                item.setItemMeta(m);
            }
            inv.setItem(corner + y * 9 + x, item);
        }
        inv.setItem(corner + 12, r.getResult());
    }

    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getRawSlot() == 53 && e.getCurrentItem() != null && e.getWhoClicked() instanceof Player p)
            plugin.getServer().getScheduler().runTask(plugin, () -> { if (p.isOnline()) open(p, h.page + 1); });
    }

    @EventHandler public void onDrag(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder(false) instanceof Holder) e.setCancelled(true); }
}
