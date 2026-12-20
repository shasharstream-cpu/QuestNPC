package ua.questnpc.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Гравець натиснув ПКМ по NPC (не Мізкоправом). Скасування не відкриває діалог чи меню. */
public class NpcInteractEvent extends PlayerEvent implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final int npcId;
    private boolean cancelled;

    public NpcInteractEvent(Player player, int npcId) {
        super(player);
        this.npcId = npcId;
    }

    public int getNpcId() {
        return npcId;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
