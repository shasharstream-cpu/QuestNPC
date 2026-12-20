package ua.questnpc.api;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerEvent;

/** Гравець завершив квест (статус DONE, до видачі нагород). */
public class QuestCompleteEvent extends PlayerEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final String questId;

    public QuestCompleteEvent(Player player, String questId) {
        super(player);
        this.questId = questId;
    }

    public String getQuestId() {
        return questId;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
