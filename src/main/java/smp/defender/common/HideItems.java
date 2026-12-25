package smp.defender.common;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.*;
import com.github.retrooper.packetevents.protocol.item.ItemStack;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.*;
import java.util.*;

/** Leaves the player's own items out of what is sent to them while the radio is open. The real items are never touched. */
final class HideItems extends PacketListenerAbstract {
    private static final int RADIO_SLOTS = 54, ALL_SLOTS = 90;
    private final Set<UUID> watching;

    private HideItems(Set<UUID> watching) { this.watching = watching; }

    /** Returns the action that turns it off again. */
    static Runnable start(Set<UUID> watching) {
        PacketListenerCommon listener = PacketEvents.getAPI().getEventManager().registerListener(new HideItems(watching));
        return () -> PacketEvents.getAPI().getEventManager().unregisterListener(listener);
    }

    @Override public void onPacketSend(PacketSendEvent e) {
        UUID id = e.getUser().getUUID();
        if (id == null || !watching.contains(id)) return;
        if (e.getPacketType() == PacketType.Play.Server.WINDOW_ITEMS) {
            var packet = new WrapperPlayServerWindowItems(e);
            if (packet.getWindowId() == 0 || packet.getItems().size() != ALL_SLOTS) return;
            List<ItemStack> items = new ArrayList<>(packet.getItems());
            for (int i = RADIO_SLOTS; i < ALL_SLOTS; i++) items.set(i, ItemStack.EMPTY);
            packet.setItems(items);
            e.markForReEncode(true);
        } else if (e.getPacketType() == PacketType.Play.Server.SET_SLOT) {
            var packet = new WrapperPlayServerSetSlot(e);
            if (packet.getWindowId() <= 0 || packet.getSlot() < RADIO_SLOTS) return;
            packet.setItem(ItemStack.EMPTY);
            e.markForReEncode(true);
        }
    }
}
