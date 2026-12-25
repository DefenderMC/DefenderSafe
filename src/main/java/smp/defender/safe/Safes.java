package smp.defender.safe;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.time.Duration;
import java.util.*;
import java.util.logging.Level;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import smp.defender.common.*;

/**
 * A safe is an invisible barrier block with the safe model over it. Barriers can't be broken, blown up, pushed or emptied by hoppers,
 * and they stay shut even when this plugin is not running.
 */
final class Safes implements Listener {
    /** The keypad one player is looking at. */
    private static final class Keypad implements ScreenHolder {
        final Block block; final SafeScreen.State state; final String typed, note; final boolean choosing; Inventory inv;
        Keypad(Block block, SafeScreen.State state, String typed, String note, boolean choosing) {
            this.block = block; this.state = state; this.typed = typed; this.note = note; this.choosing = choosing;
        }
        @Override public Inventory getInventory() { return inv; }
    }

    /** The inside of a safe that is open now. Everyone looking into the same safe shares it. */
    private static final class Inside implements InventoryHolder {
        final Block block; Inventory inv; boolean changed;
        Inside(Block block) { this.block = block; }
        @Override public Inventory getInventory() { return inv; }
    }

    private static final int REPAIR = 2, REACH = 8, BAR = 40;
    private static final Key UI = Key.key("stalin", "safe_ui");
    private static final TextColor GOLD = TextColor.color(0xFFCD50), ORANGE = TextColor.color(0xFF8C28), DARK = TextColor.color(0x32343C);

    private final DefenderSafe plugin;
    private final Screens screens;
    private final SafeScreen screen = new SafeScreen();
    private final NamespacedKey safeKey = Keys.of("safe"), drillKey = Keys.of("safe_drill"), coverKey = Keys.of("safe_cover"), partKey = Keys.of("safe_drill_part");
    private final Map<Block, Inside> open = new HashMap<>();
    private final Map<Block, Drill> drills = new HashMap<>();
    private final Tries<Block> tries = new Tries<>();
    private final String bar, back = "\uE100";

    Safes(DefenderSafe plugin, Screens screens) {
        this.plugin = plugin;
        this.screens = screens;
        Properties glyphs = new Properties();
        try (var in = getClass().getResourceAsStream("/safe.properties")) { glyphs.load(in); }
        catch (java.io.IOException e) { throw new IllegalStateException(e); }
        bar = (char) Integer.parseInt(glyphs.getProperty("cell").split(",")[0]) + back;
        ShapedRecipe safe = new ShapedRecipe(safeKey, safe());
        safe.shape("IOI", "OCO", "IOI");
        safe.setIngredient('I', Material.IRON_BLOCK);
        safe.setIngredient('O', Material.OBSIDIAN);
        safe.setIngredient('C', Material.COMPARATOR);
        plugin.getServer().addRecipe(safe);
        ShapedRecipe drill = new ShapedRecipe(drillKey, drill());
        drill.shape("IRI", "DBD", "DND");
        drill.setIngredient('I', Material.IRON_BLOCK);
        drill.setIngredient('R', Material.REDSTONE_BLOCK);
        drill.setIngredient('D', Material.DIAMOND);
        drill.setIngredient('B', Material.BLAZE_ROD);
        drill.setIngredient('N', Material.NETHERITE_INGOT);
        plugin.getServer().addRecipe(drill);
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::second, 20, 20);
        for (World w : plugin.getServer().getWorlds()) for (Chunk c : w.getLoadedChunks()) if (c.isEntitiesLoaded()) check(c, List.of(c.getEntities()));
    }

    /** Working drills are given back when their chunk is loaded again. */
    void close() {
        for (Inside i : List.copyOf(open.values())) {
            for (HumanEntity p : List.copyOf(i.inv.getViewers())) p.closeInventory();
            write(i);
        }
        open.clear();
    }

    private void later(Runnable r) { if (plugin.isEnabled()) plugin.getServer().getScheduler().runTask(plugin, r); }

    // ---- the items

    private static ItemStack item(Material type, NamespacedKey mark, String model, String name, TextColor color, String about) {
        ItemStack i = new ItemStack(type);
        ItemMeta m = i.getItemMeta();
        m.getPersistentDataContainer().set(mark, PersistentDataType.BYTE, (byte) 1);
        m.setItemModel(new NamespacedKey("stalin", model));
        m.setMaxStackSize(1);
        m.itemName(Component.text(name, color));
        m.lore(List.of(Component.text(about, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        i.setItemMeta(m);
        return i;
    }

    private ItemStack safe() { return item(Material.REINFORCED_DEEPSLATE, safeKey, "safe", "Safe", NamedTextColor.AQUA, "Place it and choose a PIN"); }
    private ItemStack drill() { return item(Material.ECHO_SHARD, drillKey, "safe_drill", "Safe Drill", GOLD, "Right-click someone's safe to break in. Works once."); }

    private static boolean is(ItemStack i, Material type, NamespacedKey mark) {
        return i != null && i.getType() == type && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(mark, PersistentDataType.BYTE);
    }
    private boolean isSafeItem(ItemStack i) { return is(i, Material.REINFORCED_DEEPSLATE, safeKey); }
    private boolean isDrill(ItemStack i) { return is(i, Material.ECHO_SHARD, drillKey); }

    private static void give(Player p, ItemStack i) { for (ItemStack left : p.getInventory().addItem(i).values()) p.getWorld().dropItem(p.getLocation(), left); }

    /** The drill is an echo shard underneath, so it must not work as one. */
    @EventHandler public void onCraft(PrepareItemCraftEvent e) { for (ItemStack i : e.getInventory().getMatrix()) if (isDrill(i)) { e.getInventory().setResult(null); return; } }
    @EventHandler public void onCrafter(CrafterCraftEvent e) {
        if (e.getBlock().getState(false) instanceof Container c) for (ItemStack i : c.getInventory().getContents()) if (isDrill(i)) { e.setCancelled(true); return; }
    }
    @EventHandler public void onJoin(PlayerJoinEvent e) { e.getPlayer().discoverRecipe(safeKey); e.getPlayer().discoverRecipe(drillKey); }

    // ---- the block and its model

    private static Location middle(Block b) { return b.getLocation().add(0.5, 0.5, 0.5); }
    private static String name(Block b) { return b.getX() + "," + b.getY() + "," + b.getZ(); }
    private static String place(Block b) { return b.getX() + " " + b.getY() + " " + b.getZ(); }

    private boolean isCover(Entity e, Block b) { return e instanceof ItemDisplay && name(b).equals(e.getPersistentDataContainer().get(coverKey, PersistentDataType.STRING)); }

    private ItemDisplay cover(Block b) {
        for (Entity e : b.getWorld().getNearbyEntities(middle(b), 0.3, 0.3, 0.3)) if (isCover(e, b)) return (ItemDisplay) e;
        return null;
    }

    private static ItemStack picture(String model) {
        ItemStack i = new ItemStack(Material.PAPER);
        ItemMeta m = i.getItemMeta();
        m.setItemModel(new NamespacedKey("stalin", model));
        i.setItemMeta(m);
        return i;
    }

    private ItemDisplay show(Block b, float yaw, String model, NamespacedKey mark, Vector3f move) {
        return b.getWorld().spawn(middle(b), ItemDisplay.class, d -> {
            d.setItemStack(picture(model));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setRotation(yaw, 0);
            d.setTransformation(new Transformation(move, new Quaternionf(), new Vector3f(1), new Quaternionf()));
            d.getPersistentDataContainer().set(mark, PersistentDataType.STRING, name(b));
        });
    }

    /** Shows the door the way it is now, and puts the model back if something removed it. */
    private void draw(Block b, SafeData s) {
        String model = s.broken ? "safe_broken" : open.containsKey(b) ? "safe_open" : "safe";
        ItemDisplay d = cover(b);
        if (d == null) show(b, s.yaw, model, coverKey, new Vector3f()); else d.setItemStack(picture(model));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onPlace(BlockPlaceEvent e) {
        if (!isSafeItem(e.getItemInHand())) return;
        Player p = e.getPlayer();
        Block b = e.getBlockPlaced();
        float yaw = b.getLocation().setDirection(p.getFacing().getOppositeFace().getDirection()).getYaw();
        later(() -> {
            if (b.getType() != Material.REINFORCED_DEEPSLATE) return;
            b.setType(Material.BARRIER);
            SafeData s = new SafeData(p.getUniqueId(), p.getName(), yaw);
            s.save(b);
            tries.forget(b);
            draw(b, s);
            b.getWorld().playSound(middle(b), "minecraft:block.anvil.place", SoundCategory.BLOCKS, 0.4f, 0.7f);
            if (p.isOnline()) keypad(p, b, "", null, true);
        });
    }

    private void remove(Block b) {
        SafeData.delete(b);
        b.setType(Material.AIR);
        tries.forget(b);
        for (Entity e : b.getWorld().getNearbyEntities(middle(b), 0.3, 0.3, 0.3)) if (isCover(e, b)) e.remove();
    }

    /** Only creative players get this far. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true) public void onBreak(BlockBreakEvent e) {
        if (!SafeData.at(e.getBlock())) return;
        e.setCancelled(true);
        say(e.getPlayer(), "Safes can't be broken. The owner can pick it up, or use /safe remove");
    }

    @EventHandler public void onLoad(EntitiesLoadEvent e) { check(e.getChunk(), e.getEntities()); }

    /** Tidies up a chunk that was just loaded: models without a safe, safes without a model, and drills a restart interrupted. */
    private void check(Chunk c, List<Entity> entities) {
        List<Block> safes = SafeData.in(c);
        Set<String> covered = new HashSet<>();
        for (Entity e : entities) {
            String cover = e.getPersistentDataContainer().get(coverKey, PersistentDataType.STRING), part = e.getPersistentDataContainer().get(partKey, PersistentDataType.STRING);
            if (cover != null && (safes.stream().noneMatch(b -> name(b).equals(cover)) || !covered.add(cover))) e.remove();
            if (part != null && drills.values().stream().noneMatch(d -> d.parts.contains(e.getUniqueId()))) e.remove();
        }
        if (!safes.isEmpty()) later(() -> {
            for (Block b : safes) {
                if (!b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) continue;
                SafeData s = SafeData.load(b);
                if (s == null) continue;
                if (s.drill && !drills.containsKey(b)) {
                    s.drill = false;
                    s.save(b);
                    b.getWorld().dropItem(front(b, s), drill());
                }
                draw(b, s);
            }
        });
    }

    // ---- using it

    private static void say(Player p, String text) { p.sendActionBar(Component.text(text, NamedTextColor.RED)); }

    @EventHandler(priority = EventPriority.LOWEST) public void onUse(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.BARRIER || !SafeData.at(b)) return;
        Player p = e.getPlayer();
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) { hit(p, b); return; }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        if (p.isSneaking() && e.getItem() != null && !isDrill(e.getItem())) return; // building against it
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) later(() -> use(p, b));
    }

    /** The part of the drill you can hit and click. */
    private Block drilledBy(Entity e) {
        if (!(e instanceof Interaction)) return null;
        for (var d : drills.entrySet()) if (d.getValue().parts.contains(e.getUniqueId())) return d.getKey();
        return null;
    }

    @EventHandler public void onUse(PlayerInteractEntityEvent e) {
        Block b = drilledBy(e.getRightClicked());
        if (b == null) return;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND) later(() -> use(e.getPlayer(), b));
    }

    @EventHandler public void onAttack(PrePlayerAttackEntityEvent e) {
        Block b = drilledBy(e.getAttacked());
        if (b == null) return;
        e.setCancelled(true);
        hit(e.getPlayer(), b);
    }

    private static boolean near(HumanEntity p, Block b) {
        return p.getWorld().equals(b.getWorld()) && p.getLocation().distanceSquared(middle(b)) < REACH * REACH && p.getGameMode() != GameMode.SPECTATOR && !p.isDead();
    }

    private void use(Player p, Block b) {
        SafeData s = p.isOnline() && near(p, b) ? SafeData.load(b) : null;
        if (s == null) return;
        if (cover(b) == null) draw(b, s);
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean mine = s.ownedBy(p.getUniqueId());
        if (isDrill(hand)) startDrill(p, b, s, hand);
        else if (s.broken && mine && hand.getType() == Material.IRON_BLOCK && !hand.hasItemMeta()) repair(p, b, s, hand);
        else if (s.broken) {
            if (mine) say(p, "Your safe is broken. Hold " + REPAIR + " iron blocks and right-click to fix it");
            lookInside(p, b, s);
        } else if (!s.hasPin() && !mine) say(p, s.ownerName + " has not chosen a PIN yet");
        else keypad(p, b, "", null, !s.hasPin());
    }

    private void repair(Player p, Block b, SafeData s, ItemStack hand) {
        if (hand.getAmount() < REPAIR) { say(p, "You need " + REPAIR + " iron blocks to fix it"); return; }
        if (p.getGameMode() != GameMode.CREATIVE) hand.setAmount(hand.getAmount() - REPAIR);
        shut(b);
        s = SafeData.load(b); // closing it saved the items
        s.broken = false;
        s.save(b);
        draw(b, s);
        b.getWorld().playSound(middle(b), "minecraft:block.anvil.use", SoundCategory.BLOCKS, 0.7f, 1);
        p.sendActionBar(Component.text("Fixed! Your PIN is the same as before.", NamedTextColor.GREEN));
    }

    // ---- the keypad

    private SafeScreen.State state(Player p, Block b, SafeData s, String typed, String note, boolean choosing) {
        long now = System.currentTimeMillis(), wait = choosing ? 0 : (tries.wait(b, p.getUniqueId(), now) + 999) / 1000;
        int left = tries.left(b, p.getUniqueId(), now);
        boolean mine = s.ownedBy(p.getUniqueId());
        if (wait > 0) return new SafeScreen.State("LOCKED", "Wait " + wait / 60 + ":" + (wait % 60 < 10 ? "0" : "") + wait % 60, "NO TRIES LEFT", "", false, true, mine, s.hasPin());
        return new SafeScreen.State(choosing ? "CHOOSE A PIN" : "ENTER PIN", choosing ? "Type 4 numbers" : s.ownerName + "'s safe",
            note != null ? note : choosing ? "DON'T FORGET IT" : left + (left == 1 ? " TRY LEFT" : " TRIES LEFT"), typed, choosing, false, mine, s.hasPin());
    }

    private void keypad(Player p, Block b, String typed, String note, boolean choosing) {
        SafeData s = SafeData.load(b);
        if (s == null) return;
        SafeScreen.State st = state(p, b, s, typed, note, choosing);
        Keypad k = new Keypad(b, st, typed, note, choosing);
        k.inv = plugin.getServer().createInventory(k, 54, screen.draw(st));
        screens.show(p, k.inv);
    }

    @EventHandler public void onKey(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder(false) instanceof Keypad k)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 18 || slot >= 63 || e.getClick() == ClickType.DOUBLE_CLICK || !e.getClick().isMouseClick() || !(e.getWhoClicked() instanceof Player p)) return;
        later(() -> press(p, k, slot / 9 - 2, slot % 9));
    }

    private void press(Player p, Keypad k, int row, int col) {
        Block b = k.block;
        // Only the screen that is open now counts, so one click never works twice.
        if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder(false) != k) return;
        SafeData s = near(p, b) ? SafeData.load(b) : null;
        if (s == null || s.broken) { p.closeInventory(); return; }
        boolean mine = s.ownedBy(p.getUniqueId());
        if (row == 4) {
            if (!mine || col == 4) return;
            Screens.click(p);
            if (col > 4) pickUp(p, k, s);
            else if (s.hasPin()) keypad(p, b, "", null, !k.choosing);
            return;
        }
        long now = System.currentTimeMillis();
        if (!k.choosing && tries.wait(b, p.getUniqueId(), now) > 0) { sound(p, "minecraft:block.note_block.bass", 0.6f); keypad(p, b, "", null, false); return; }
        int key = row * 3 + col / 3;
        Screens.click(p);
        if (key == 9) { keypad(p, b, "", null, k.choosing); return; }
        if (key != 11) { keypad(p, b, k.typed.length() < 4 ? k.typed + (key == 10 ? 0 : key + 1) : k.typed, null, k.choosing); return; }
        if (k.typed.length() < 4) { keypad(p, b, k.typed, "TYPE 4 NUMBERS", k.choosing); return; }
        if (k.choosing) {
            if (!mine) return;
            s.setPin(k.typed);
            s.save(b);
            tries.forget(b);
            sound(p, "minecraft:block.note_block.pling", 1.6f);
            keypad(p, b, "", "PIN SAVED", false);
        } else if (s.rightPin(k.typed)) {
            tries.clear(b, p.getUniqueId());
            lookInside(p, b, s);
        } else {
            tries.wrong(b, p.getUniqueId(), now);
            b.getWorld().playSound(middle(b), "minecraft:block.note_block.bass", SoundCategory.BLOCKS, 1, 0.6f);
            keypad(p, b, "", "WRONG PIN, " + tries.left(b, p.getUniqueId(), now) + " LEFT", false);
        }
    }

    private static void sound(Player p, String name, float pitch) { p.playSound(p, name, SoundCategory.BLOCKS, 0.7f, pitch); }

    private void pickUp(Player p, Keypad k, SafeData s) {
        String problem = null;
        if (drills.containsKey(k.block)) problem = "STOP THE DRILL FIRST";
        else {
            shut(k.block);
            try { if (Arrays.stream(SafeData.load(k.block).items()).anyMatch(Objects::nonNull)) problem = "EMPTY IT FIRST"; }
            catch (RuntimeException e) { problem = "CAN'T READ THE ITEMS"; plugin.getLogger().log(Level.SEVERE, "Could not read the safe at " + place(k.block), e); }
        }
        if (problem != null) { sound(p, "minecraft:block.note_block.bass", 0.6f); keypad(p, k.block, "", problem, k.choosing); return; }
        p.closeInventory();
        remove(k.block);
        give(p, safe());
        sound(p, "minecraft:entity.item.pickup", 0.8f);
    }

    // ---- the inside

    private void lookInside(Player p, Block b, SafeData s) {
        Inside i = open.get(b);
        if (i == null) {
            i = new Inside(b);
            i.inv = plugin.getServer().createInventory(i, SafeData.SLOTS, Component.text(s.ownerName + "'s safe"));
            try { i.inv.setContents(s.items()); }
            catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not read the safe at " + place(b) + ". Nothing was changed.", e);
                say(p, "This safe's items can't be read. Tell an admin, nothing was deleted.");
                p.closeInventory();
                return;
            }
            open.put(b, i);
            draw(b, s);
            b.getWorld().playSound(middle(b), "minecraft:block.iron_door.open", SoundCategory.BLOCKS, 0.8f, 0.8f);
        }
        if (p.openInventory(i.inv) == null) later(() -> shutIfEmpty(b));
    }

    /** Saves right after every change, so a crash never loses more than a chest would. */
    private void changed(Inside i) {
        if (i.changed) return;
        i.changed = true;
        later(() -> write(i));
    }

    private void write(Inside i) {
        i.changed = false;
        if (open.get(i.block) != i) return;
        SafeData s = SafeData.load(i.block);
        if (s == null) return;
        s.setItems(i.inv.getContents());
        s.save(i.block);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onMove(InventoryClickEvent e) { if (e.getView().getTopInventory().getHolder(false) instanceof Inside i) changed(i); }
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true) public void onMove(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder(false) instanceof Inside i) changed(i); }

    @EventHandler public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Inside i)) return;
        write(i);
        later(() -> shutIfEmpty(i.block));
    }

    private void shutIfEmpty(Block b) {
        Inside i = open.get(b);
        if (i == null || !i.inv.getViewers().isEmpty()) return;
        write(i);
        open.remove(b);
        SafeData s = SafeData.load(b);
        if (s == null) return;
        draw(b, s);
        b.getWorld().playSound(middle(b), "minecraft:block.iron_door.close", SoundCategory.BLOCKS, 0.8f, 0.8f);
    }

    /** Closes it for everyone who is looking inside, and saves it. */
    private void shut(Block b) {
        Inside i = open.get(b);
        if (i == null) return;
        for (HumanEntity p : List.copyOf(i.inv.getViewers())) p.closeInventory();
        shutIfEmpty(b);
    }

    // ---- the drill

    private static Vector ahead(SafeData s) { return new Vector(-Math.sin(Math.toRadians(s.yaw)), 0, Math.cos(Math.toRadians(s.yaw))); }
    private static Location front(Block b, SafeData s) { return middle(b).add(ahead(s).multiply(0.9)); }

    private void startDrill(Player p, Block b, SafeData s, ItemStack hand) {
        String problem = null;
        if (s.ownedBy(p.getUniqueId())) problem = "This is your own safe";
        else if (s.broken) problem = "It's already broken open";
        else if (drills.containsKey(b)) problem = "Someone is already drilling it";
        else if (plugin.getServer().getPlayer(s.owner) == null) problem = "You can only drill while " + s.ownerName + " is online";
        else if (!front(b, s).getBlock().isPassable()) problem = "Clear the space in front of the safe first";
        if (problem != null) { say(p, problem); return; }
        hand.setAmount(hand.getAmount() - 1);
        s.drill = true;
        s.save(b);
        Drill d = new Drill();
        drills.put(b, d);
        d.parts.add(show(b, s.yaw, "safe_drill_on", partKey, new Vector3f(2.9f / 16, 0, 10.8f / 16)).getUniqueId());
        // The drill stands a little to the side of the middle, where the keypad is.
        Vector ahead = ahead(s), side = new Vector(ahead.getZ(), 0, -ahead.getX());
        d.parts.add(b.getWorld().spawn(middle(b).add(ahead.clone().multiply(0.72)).add(side.multiply(2.9 / 16)).subtract(0, 0.5, 0), Interaction.class, i -> {
            i.setInteractionWidth(0.45f);
            i.setInteractionHeight(0.5f);
            i.setResponsive(true);
            i.getPersistentDataContainer().set(partKey, PersistentDataType.STRING, name(b));
        }).getUniqueId());
        d.parts.add(b.getWorld().spawn(middle(b).add(0, 0.7, 0), TextDisplay.class, t -> {
            t.text(progress(d));
            t.setBillboard(Display.Billboard.CENTER);
            t.setBackgroundColor(Color.fromARGB(200, 18, 18, 22));
            t.getPersistentDataContainer().set(partKey, PersistentDataType.STRING, name(b));
        }).getUniqueId());
        b.getWorld().playSound(middle(b), "minecraft:block.anvil.land", SoundCategory.BLOCKS, 1, 0.8f);
        Player owner = plugin.getServer().getPlayer(s.owner);
        if (owner == null) return;
        owner.showTitle(Title.title(Component.text("Your safe!", NamedTextColor.RED), Component.text("Someone is drilling it at " + place(b), GOLD), Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(4), Duration.ofMillis(500))));
        owner.sendMessage(Component.text("Someone is drilling your safe at " + place(b) + "! Hit the drill " + Drill.HITS + " times to stop it.", NamedTextColor.RED));
        owner.playSound(owner, "minecraft:block.bell.use", SoundCategory.MASTER, 1, 0.7f);
    }

    private Component progress(Drill d) {
        int on = BAR * d.done / Drill.SECONDS;
        return Component.text().append(Component.text("DRILLING " + d.percent() + "%", GOLD), Component.newline(),
            Component.text(bar.repeat(on), ORANGE).font(UI), Component.text(bar.repeat(BAR - on), DARK).font(UI), Component.newline(),
            Component.text(d.left() + " left", NamedTextColor.WHITE)).build();
    }

    private void hit(Player p, Block b) {
        Drill d = drills.get(b);
        if (d == null || !near(p, b)) return;
        SafeData s = SafeData.load(b);
        if (s == null) return;
        if (!s.ownedBy(p.getUniqueId())) { say(p, "Only " + s.ownerName + " can stop the drill"); return; }
        if (!d.hit(System.currentTimeMillis())) return;
        b.getWorld().playSound(middle(b), "minecraft:entity.iron_golem.hurt", SoundCategory.BLOCKS, 1, 1.4f);
        if (d.hits < Drill.HITS) { p.sendActionBar(Component.text("Hit it " + (Drill.HITS - d.hits) + " more times!", GOLD)); return; }
        endDrill(b, d);
        s.drill = false;
        s.save(b);
        b.getWorld().dropItem(front(b, s), drill());
        p.sendActionBar(Component.text("You stopped the drill!", NamedTextColor.GREEN));
    }

    private void endDrill(Block b, Drill d) {
        drills.remove(b);
        for (UUID id : d.parts) { Entity e = plugin.getServer().getEntity(id); if (e != null) e.remove(); }
    }

    /** Once a second: drills, waiting times on keypads, and players who left an open safe. */
    private void second() {
        for (var e : List.copyOf(drills.entrySet())) work(e.getKey(), e.getValue());
        tries.clean(System.currentTimeMillis());
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder(false);
            if (h instanceof Inside i && !near(p, i.block)) p.closeInventory();
            if (!(h instanceof Keypad k)) continue;
            SafeData s = near(p, k.block) ? SafeData.load(k.block) : null;
            if (s == null || s.broken) p.closeInventory();
            else if (k.state.locked() && !state(p, k.block, s, k.typed, k.note, k.choosing).equals(k.state)) keypad(p, k.block, "", null, k.choosing);
        }
    }

    /** A drill in a chunk that is not loaded waits. */
    private void work(Block b, Drill d) {
        World w = b.getWorld();
        if (!w.isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) return;
        SafeData s = SafeData.load(b);
        if (s == null) { endDrill(b, d); return; }
        d.done++;
        if (d.done < Drill.SECONDS) {
            if (plugin.getServer().getEntity(d.parts.get(2)) instanceof TextDisplay t) t.text(progress(d));
            w.playSound(middle(b), "minecraft:block.grindstone.use", SoundCategory.BLOCKS, 3, d.done % 2 == 0 ? 0.6f : 0.7f);
            w.spawnParticle(Particle.ELECTRIC_SPARK, middle(b).add(ahead(s).multiply(0.4)).subtract(0, 0.1, 0), 5, 0.1, 0.1, 0.1, 0.2);
            return;
        }
        endDrill(b, d);
        s.drill = false;
        s.broken = true;
        s.save(b);
        draw(b, s);
        w.playSound(middle(b), "minecraft:entity.zombie.break_wooden_door", SoundCategory.BLOCKS, 2, 0.6f);
        w.spawnParticle(Particle.LARGE_SMOKE, middle(b).add(ahead(s).multiply(0.5)), 15, 0.2, 0.3, 0.2, 0.02);
        Player owner = plugin.getServer().getPlayer(s.owner);
        if (owner != null) owner.sendMessage(Component.text("Your safe at " + place(b) + " was broken open! Fix it with " + REPAIR + " iron blocks.", NamedTextColor.RED));
    }

    // ---- /safe

    boolean command(CommandSender s, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("remove")) {
            Block b = s instanceof Player p ? p.getTargetBlockExact(6) : null;
            if (b == null || !SafeData.at(b)) { s.sendMessage(Component.text("Look at a safe first.", NamedTextColor.RED)); return true; }
            shut(b);
            ItemStack[] items;
            try { items = SafeData.load(b).items(); }
            catch (RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not read the safe at " + place(b), e);
                s.sendMessage(Component.text("Its items can't be read, so it was not removed. See the log.", NamedTextColor.RED));
                return true;
            }
            Drill d = drills.get(b);
            if (d != null) { endDrill(b, d); b.getWorld().dropItem(middle(b), drill()); }
            remove(b);
            b.getWorld().dropItem(middle(b), safe());
            for (ItemStack i : items) if (i != null) b.getWorld().dropItem(middle(b), i);
            s.sendMessage(Component.text("Removed the safe and dropped what was inside.", NamedTextColor.GREEN));
            return true;
        }
        boolean drill = args.length > 0 && args[0].equalsIgnoreCase("drill");
        int at = drill ? 1 : 0;
        Player to = args.length > at ? plugin.getServer().getPlayerExact(args[at]) : s instanceof Player p ? p : null;
        if (to == null) { s.sendMessage(Component.text("Player not found. Use /safe " + (drill ? "drill " : "") + "<player>", NamedTextColor.RED)); return true; }
        give(to, drill ? drill() : safe());
        s.sendMessage(Component.text("Gave a " + (drill ? "drill" : "safe") + " to " + to.getName(), NamedTextColor.GREEN));
        return true;
    }
}
