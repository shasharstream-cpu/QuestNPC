package ua.questnpc;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import ua.questnpc.api.QuestNpcApi;

/** Реалізація публічного API: тонкий шар над внутрішніми структурами плагіна. */
final class ApiImpl implements QuestNpcApi {

    private static final String ID_RE = "[a-z0-9_\\-]+";

    private final QuestNPC pl;

    ApiImpl(QuestNPC plugin) {
        this.pl = plugin;
    }

    // ------------------------------------------------------------ NPC

    @Override
    public int createNpc(String name, String skin, Location loc, String mobType) {
        if (loc == null || loc.getWorld() == null) {
            throw new IllegalArgumentException("loc must have a world");
        }
        return pl.createNpc(name == null ? "NPC" : name, skin == null ? "" : skin, loc, mobType == null ? "" : mobType).id;
    }

    @Override
    public boolean removeNpc(int npcId) {
        QuestNPC.Npc n = pl.npcs.get(npcId);
        if (n == null) {
            return false;
        }
        pl.removeNpc(n);
        return true;
    }

    @Override
    public Set<Integer> npcIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(pl.npcs.keySet()));
    }

    @Override
    public Integer npcIdOf(Entity entity) {
        return entity == null ? null : pl.npcIdOf(entity);
    }

    @Override
    public Location npcLocation(int npcId) {
        QuestNPC.Npc n = pl.npcs.get(npcId);
        return n == null || n.loc == null ? null : n.loc.clone();
    }

    @Override
    public boolean setDialog(int npcId, String treeJson) {
        QuestNPC.Npc n = pl.npcs.get(npcId);
        if (n == null || treeJson == null) {
            return false;
        }
        try {
            n.root = pl.nodeFromJson(JsonParser.parseString(treeJson).getAsJsonObject(), null, "", 0);
        } catch (RuntimeException ex) {
            pl.getLogger().warning("API: пошкоджений діалог для NPC " + npcId + ": " + ex.getMessage());
            return false;
        }
        pl.save();
        return true;
    }

    @Override
    public boolean setLife(int npcId, ConfigurationSection section) {
        if (!pl.npcs.containsKey(npcId) || section == null || pl.life == null) {
            return false;
        }
        pl.life.apiSet(npcId, section);
        return true;
    }

    // ------------------------------------------------------------ Квести

    private static String norm(String id) {
        return id == null ? "" : id.toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean putQuest(String questId, ConfigurationSection section) {
        String id = norm(questId);
        if (!id.matches(ID_RE) || section == null) {
            return false;
        }
        QuestNPC.Quest q = pl.parseQuest(id, section);
        if (q == null) {
            return false;
        }
        pl.quests.put(id, q);
        pl.saveQuests();
        return true;
    }

    @Override
    public boolean removeQuest(String questId) {
        String id = norm(questId);
        if (pl.quests.remove(id) == null) {
            return false;
        }
        for (QuestNPC.Line ln : pl.lines.values()) {
            ln.quests.remove(id);
        }
        pl.saveQuests();
        return true;
    }

    @Override
    public boolean hasQuest(String questId) {
        return pl.quests.containsKey(norm(questId));
    }

    @Override
    public Set<String> questIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(pl.quests.keySet()));
    }

    @Override
    public boolean putLine(String lineId, ConfigurationSection s) {
        String id = norm(lineId);
        if (!id.matches(ID_RE) || s == null) {
            return false;
        }
        QuestNPC.Line ln = new QuestNPC.Line();
        ln.id = id;
        ln.name = s.getString("name", id);
        ln.description = s.getString("description", "");
        for (String qid : s.getStringList("quests")) {
            String k = norm(qid);
            if (pl.quests.containsKey(k)) {
                ln.quests.add(k);
            }
        }
        ln.xp = s.getInt("rewards.xp", 0);
        ln.commands = new ArrayList<>(s.getStringList("rewards.commands"));
        pl.lines.put(id, ln);
        pl.saveQuests();
        return true;
    }

    @Override
    public boolean removeLine(String lineId) {
        if (pl.lines.remove(norm(lineId)) == null) {
            return false;
        }
        pl.saveQuests();
        return true;
    }

    @Override
    public String questStatus(Player player, String questId) {
        QuestNPC.QState st = pl.stateOf(player, norm(questId));
        return st == null ? null : st.status;
    }

    // ------------------------------------------------------------ Місця

    @Override
    public String createBoard(String name, Location block, List<String> questIds, int pick, String rotate) {
        if (block == null || block.getWorld() == null) {
            throw new IllegalArgumentException("block must have a world");
        }
        return pl.boards.apiCreate(name, block, questIds, pick, rotate);
    }

    @Override
    public boolean setBoardQuests(String boardId, List<String> questIds) {
        return pl.boards.apiSetQuests(boardId, questIds);
    }

    @Override
    public boolean removeBoard(String boardId) {
        return pl.boards.apiRemove(boardId);
    }

    @Override
    public String createZone(String name, Location center, double radius, String enterTitle, String enterSubtitle, String leaveText) {
        if (center == null || center.getWorld() == null) {
            throw new IllegalArgumentException("center must have a world");
        }
        return pl.places.apiCreateZone(name == null ? "zone" : name, center, radius, enterTitle, enterSubtitle, leaveText);
    }

    @Override
    public boolean removeZone(String zoneId) {
        return pl.places.apiRemoveZone(zoneId);
    }

    // ------------------------------------------------------------ Репутація

    @Override
    public void addReputation(Player player, String faction, int delta) {
        pl.reputation.add(player, faction, delta);
    }
}
