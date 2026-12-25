package smp.defender.safe;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.*;
import smp.defender.common.Keys;

/**
 * Everything about one safe. It is saved inside the chunk, like a chest's items, so the world and its safes always match.
 * Only a hash of the PIN is saved.
 */
final class SafeData {
    static final int SLOTS = 27;
    private static final String PREFIX = "safe_at_";
    private static final NamespacedKey OWNER = Keys.of("safe_owner"), NAME = Keys.of("safe_owner_name"), SALT = Keys.of("safe_salt"), HASH = Keys.of("safe_hash"),
        YAW = Keys.of("safe_yaw"), BROKEN = Keys.of("safe_broken"), DRILL = Keys.of("safe_has_drill"), ITEMS = Keys.of("safe_items");

    final UUID owner;
    final String ownerName;
    final float yaw;
    boolean broken;
    /** A drill is standing at it. Still true after a restart, so that drill can be given back. */
    boolean drill;
    private String salt = "", hash = "";
    private byte[] items = {};

    SafeData(UUID owner, String ownerName, float yaw) { this.owner = owner; this.ownerName = ownerName; this.yaw = yaw; }

    private static NamespacedKey key(Block b) { return Keys.of(PREFIX + (b.getX() & 15) + "_" + b.getY() + "_" + (b.getZ() & 15)); }

    static boolean at(Block b) {
        return b.getType() == Material.BARRIER && b.getChunk().getPersistentDataContainer().has(key(b), PersistentDataType.TAG_CONTAINER);
    }

    static List<Block> in(Chunk c) {
        PersistentDataContainer all = c.getPersistentDataContainer();
        if (all.isEmpty()) return List.of();
        List<Block> found = new ArrayList<>();
        for (NamespacedKey k : all.getKeys()) {
            if (!k.getNamespace().equals(Keys.SPACE) || !k.getKey().startsWith(PREFIX)) continue;
            String[] at = k.getKey().substring(PREFIX.length()).split("_");
            Block b = c.getBlock(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
            if (at(b)) found.add(b);
        }
        return found;
    }

    /** Null when there is no safe here. */
    static SafeData load(Block b) {
        if (!at(b)) return null;
        PersistentDataContainer d = b.getChunk().getPersistentDataContainer().get(key(b), PersistentDataType.TAG_CONTAINER);
        SafeData s = new SafeData(UUID.fromString(d.get(OWNER, PersistentDataType.STRING)), d.getOrDefault(NAME, PersistentDataType.STRING, "?"), d.getOrDefault(YAW, PersistentDataType.FLOAT, 0f));
        s.salt = d.getOrDefault(SALT, PersistentDataType.STRING, "");
        s.hash = d.getOrDefault(HASH, PersistentDataType.STRING, "");
        s.broken = d.has(BROKEN);
        s.drill = d.has(DRILL);
        s.items = d.getOrDefault(ITEMS, PersistentDataType.BYTE_ARRAY, new byte[0]);
        return s;
    }

    void save(Block b) {
        PersistentDataContainer all = b.getChunk().getPersistentDataContainer(), d = all.getAdapterContext().newPersistentDataContainer();
        d.set(OWNER, PersistentDataType.STRING, owner.toString());
        d.set(NAME, PersistentDataType.STRING, ownerName);
        d.set(YAW, PersistentDataType.FLOAT, yaw);
        d.set(SALT, PersistentDataType.STRING, salt);
        d.set(HASH, PersistentDataType.STRING, hash);
        if (broken) d.set(BROKEN, PersistentDataType.BYTE, (byte) 1);
        if (drill) d.set(DRILL, PersistentDataType.BYTE, (byte) 1);
        if (items.length > 0) d.set(ITEMS, PersistentDataType.BYTE_ARRAY, items);
        all.set(key(b), PersistentDataType.TAG_CONTAINER, d);
    }

    static void delete(Block b) { b.getChunk().getPersistentDataContainer().remove(key(b)); }

    boolean ownedBy(UUID who) { return owner.equals(who); }
    boolean hasPin() { return !hash.isEmpty(); }
    boolean rightPin(String pin) { return hasPin() && hash.equals(hash(salt, pin)); }

    void setPin(String pin) {
        salt = Long.toHexString(new SecureRandom().nextLong());
        hash = hash(salt, pin);
    }

    /** Throws when the items can't be read, so they are never overwritten by an empty safe. */
    ItemStack[] items() {
        ItemStack[] out = new ItemStack[SLOTS];
        if (items.length == 0) return out;
        ItemStack[] saved = ItemStack.deserializeItemsFromBytes(items);
        if (saved.length > SLOTS) throw new IllegalStateException("too many items: " + saved.length);
        for (int i = 0; i < saved.length; i++) out[i] = saved[i] == null || saved[i].isEmpty() ? null : saved[i];
        return out;
    }

    void setItems(ItemStack[] all) {
        items = Arrays.stream(all).allMatch(i -> i == null || i.isEmpty()) ? new byte[0] : ItemStack.serializeItemsAsBytes(all);
    }

    private static String hash(String salt, String pin) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
