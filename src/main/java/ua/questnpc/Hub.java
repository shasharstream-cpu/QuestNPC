package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Головне меню пера Мізкоправ і перевірка помилок у даних. */
final class Hub implements Listener {

    private final QuestNPC pl;

    Hub(QuestNPC plugin) {
        this.pl = plugin;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, pl);
    }

    void open(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&bСвіт: NPC, об'єкти, трупи", v -> pl.sync(() -> openWorld(p))));
        b.add(pl.btn("&aКвести й досягнення", v -> pl.sync(() -> openQuests(p))));
        b.add(pl.btn("&cІстоти: вороги, найманці, спавнери", v -> pl.sync(() -> pl.creatures.openList(p))));
        b.add(pl.btn("&5Місця: ефекти, скрині з лутом, зони, телепорти", v -> pl.sync(() -> pl.places.openMenu(p))));
        b.add(pl.btn("&6Дошки оголошень і статистика", v -> pl.sync(() -> pl.boards.openAdmin(p, () -> open(p)))));
        b.add(pl.btn("&6Фракції й репутація", v -> pl.sync(() -> pl.reputation.openMenu(p, () -> open(p)))));
        b.add(pl.btn("&dПредмети, сети броні, рецепти", v -> pl.sync(() -> pl.customItems.openMenu(p))));
        b.add(pl.btn("&7Сервіс: перевірка, перезавантаження", v -> pl.sync(() -> openService(p))));
        pl.showMenu(p, "&dМізкоправ", "ПКМ по блоку: створити NPC. ПКМ по NPC чи ворогу: його редактор. Shift+ПКМ у повітря: квести.",
                List.of(), b, null);
    }

    private void openWorld(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Створити NPC тут", v -> pl.sync(() -> pl.openCreate(p, p.getLocation()))));
        b.add(pl.btn("&5Квестові об'єкти й трупи", v -> pl.sync(() -> pl.objects.openList(p))));
        b.add(pl.btn("&bСпавнери ворогів", v -> pl.sync(() -> pl.creatures.openSpawners(p))));
        pl.showMenu(p, "&bСвіт", "NPC налаштовуються ПКМ пером по NPC. Список усіх: /mizkoprav list.", List.of(), b, () -> open(p));
    }

    private void openQuests(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aРедактор квестів", v -> pl.sync(() -> pl.openQuestList(p))));
        b.add(pl.btn("&6Досягнення (редактор)", v -> pl.sync(() -> pl.achievements.openList(p))));
        pl.showMenu(p, "&aКвести й досягнення", "Квестів: " + pl.quests.size() + ".", List.of(), b, () -> open(p));
    }

    private void openService(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&eПеревірка помилок", v -> pl.sync(() -> openCheck(p))));
        b.add(pl.btn("&7Перезавантажити квести", v -> pl.sync(() -> {
            p.performCommand("mizkoprav reload");
            openService(p);
        })));
        b.add(pl.btn("&cСкинути квести всім гравцям", v -> pl.sync(() -> openResetAll(p))));
        pl.showMenu(p, "&7Сервіс", "QuestNPC " + pl.getPluginMeta().getVersion(), List.of(), b, () -> open(p));
    }

    private void openResetAll(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&cТАК, скинути квести ВСІМ", v -> pl.sync(() -> {
            p.performCommand("mizkoprav resetquests all confirm");
            openService(p);
        })));
        b.add(pl.btn("&6Скинути ще й титули (першого виконавця)", v -> pl.sync(() -> {
            p.performCommand("mizkoprav resetquests all confirm");
            p.performCommand("mizkoprav title reset all");
            openService(p);
        })));
        pl.showMenu(p, "&cСкинути квести всім?",
            "Усі квести стануть невиконаними для ВСІХ гравців (і тих, хто офлайн): активні скасуються, прогрес, кулдауни й одноразові фрази зітруться. "
                + "Видані раніше нагороди не забираються. Скасувати це не можна. Перед цим зроби копію progress.yml.",
            List.of(), b, () -> openService(p));
    }

    /** Збирає список знайдених проблем у даних. */
    List<String> check() {
        List<String> out = new ArrayList<>();
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (q.giver != -1 && !pl.npcs.containsKey(q.giver)) {
                out.add("Квест " + q.id + ": NPC-видавця №" + q.giver + " немає");
            }
            int i = 1;
            for (QuestNPC.Stage sg : q.stages) {
                String t = sg.targets == null ? "" : sg.targets.trim().toLowerCase(Locale.ROOT);
                if ("killc".equals(sg.type) && !t.isEmpty() && !pl.creatures.defs.containsKey(t)) {
                    out.add("Квест " + q.id + ", етап " + i + ": ворога «" + t + "» немає");
                }
                if ("inspect".equals(sg.type) && !pl.objects.objs.containsKey(t)) {
                    out.add("Квест " + q.id + ", етап " + i + ": об'єкта «" + t + "» немає");
                }
                i++;
            }
        }
        for (QuestNPC.Npc n : pl.npcs.values()) {
            checkNode(n.root, n.id, out, 0);
        }
        for (Creatures.Def d : pl.creatures.defs.values()) {
            if (!d.playerModel && Creatures.validType(d.type) == null) {
                out.add("Ворог " + d.id + ": тип " + d.type + " недоступний");
            }
            for (Creatures.Drop dr : d.drops) {
                if (!dr.quest.isBlank() && !pl.quests.containsKey(dr.quest)) {
                    out.add("Ворог " + d.id + ": лут для неіснуючого квесту " + dr.quest);
                }
            }
        }
        for (QuestObjects.Obj o : pl.objects.objs.values()) {
            if (!o.quest.isBlank() && !pl.quests.containsKey(o.quest)) {
                out.add("Об'єкт " + o.id + ": квесту " + o.quest + " немає");
            }
        }
        for (Achievements.Ach a : pl.achievements.achs.values()) {
            if (a.type.equals("quest") && !pl.quests.containsKey(a.target)) {
                out.add("Досягнення " + a.id + ": квесту " + a.target + " немає");
            }
            if (a.type.equals("ckill") && !a.target.isBlank() && !pl.creatures.defs.containsKey(a.target)) {
                out.add("Досягнення " + a.id + ": ворога " + a.target + " немає");
            }
        }
        out.addAll(pl.customItems.problems());
        out.addAll(pl.places.problems());
        for (QuestNPC.Quest q : pl.quests.values()) {
            if (!q.reqFaction.isEmpty() && q.reqRep == 0) {
                out.add("Квест " + q.id + ": потрібна репутація «" + q.reqFaction + "», але мінімум 0 (умова завжди виконана)");
            }
        }
        return out;
    }

    private void checkNode(QuestNPC.Node n, int npcId, List<String> out, int depth) {
        if (n == null || depth > 30) {
            return;
        }
        for (QuestNPC.Choice c : n.choices) {
            String a = c.action == null ? "" : c.action.trim().toLowerCase(Locale.ROOT);
            if (a.startsWith("hire:")) {
                for (String id : a.substring(5).split(",")) {
                    String t = id.trim();
                    if (t.equals("all") || t.equals("*")) {
                        continue;
                    }
                    Creatures.Def d = pl.creatures.defs.get(t);
                    if (d == null || !d.ally) {
                        out.add("NPC №" + npcId + ": кнопка найму посилається на «" + t + "», це не найманець");
                    }
                }
            }
            if (a.startsWith("go:") && !pl.places.points.containsKey(a.substring(3).trim())) {
                out.add("NPC №" + npcId + ": кнопка телепорту посилається на пункт «" + a.substring(3).trim() + "», якого немає");
            }
            checkNode(c.next, npcId, out, depth + 1);
        }
    }

    private void openCheck(Player p) {
        List<String> issues = check();
        String body;
        if (issues.isEmpty()) {
            body = "&aПомилок не знайдено.";
        } else {
            StringBuilder sb = new StringBuilder("&eЗнайдено проблем: " + issues.size() + "\n");
            int n = 0;
            for (String s : issues) {
                if (n++ >= 25) {
                    sb.append("&7... і ще ").append(issues.size() - 25);
                    break;
                }
                sb.append("&f- ").append(s).append('\n');
            }
            body = sb.toString();
        }
        pl.showMenu(p, "&eПеревірка помилок", body, List.of(), List.of(), () -> openService(p));
    }

    /** Перо в руці + ПКМ по ворогу чи найманцю відкриває його редактор. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPenEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !pl.isWand(e.getPlayer().getInventory().getItemInMainHand())) {
            return;
        }
        Entity en = e.getRightClicked();
        String id = pl.creatures.defIdOf(en);
        if (id == null) {
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (!p.hasPermission("questnpc.admin")) {
            return;
        }
        Creatures.Def d = pl.creatures.defs.get(id);
        if (d != null) {
            pl.creatures.openEditor(p, d);
        }
    }
}
