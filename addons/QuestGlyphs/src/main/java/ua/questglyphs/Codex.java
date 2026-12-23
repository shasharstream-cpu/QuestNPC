package ua.questglyphs;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Вкладка досягнень «Гліфи Сили»: дерево відкриттів з тостами. Кожен вузол - ключ відкриття з Guides
 * (u:sigil, flow:*, seal:* ...). Досягнення завантажуються в сервер під час старту (questglyphs:codex/...),
 * а видаються, щойно Guides запише ключ гравцю. Повідомлення в чат вимкнено, тост бачить лише сам гравець.
 */
final class Codex implements Listener {
    /** Вузол дерева: ключ відкриття, батько (ключ або null для кореня), іконка (item_model), назва, опис, рамка. */
    record Node(String key, String parent, String icon, String vanilla, String title, String desc, String frame, String color) {
    }

    static final List<Node> NODES = List.of(
            new Node("root", null, "questmagic:guide_spell", "minecraft:book", "Гліфи Сили",
                    "Магія цього світу пише сигілами, врізається гліфами й дихає гліцинією.", "task", "#c8a0ff"),
            // ---- енергія і гліфи
            new Node("u:charged", "root", "questglyphs:charged_amethyst", "minecraft:amethyst_shard", "Камінь, що тримає світло",
                    "Заряджений аметист. Енергія для гліфів, сувоїв і обрядів. Нотатки Різьбяра знають більше.", "task", "#5cf0d8"),
            new Node("u:glyph", "u:charged", "questglyphs:glyph_storm_1", "minecraft:echo_shard", "Уламок Потоку",
                    "Гліф - застиглий Потік. Його врізають у зброю, броню чи фокус.", "task", "#5cf0d8"),
            new Node("flow:*", "u:glyph", "questglyphs:glyph_frost_2", "minecraft:echo_shard", "Перший різьб",
                    "Гліф ліг у гніздо назавжди. Відтепер річ пам'ятає свій Потік.", "goal", "#5cf0d8"),
            // ---- сигіли й заклинання
            new Node("u:sigil", "root", "questmagic:sigil_kenaz", "minecraft:paper", "Літера магії",
                    "Сигіл: Стихія, Форма чи Сила. Книга Заклинача тепер розповість про всі 24.", "task", "#c8a0ff"),
            new Node("u:parchment", "u:sigil", "questmagic:parchment", "minecraft:paper", "Чистий аркуш",
                    "На пергамент лягає три сигіли. Стихія і Форма - вже заклинання.", "task", "#c8a0ff"),
            new Node("u:focus", "u:parchment", "questmagic:focus_wood", "minecraft:stick", "Провідник",
                    "Фокус в одній руці, сувій у другій. Затисни ПКМ, поки коло не замкнеться.", "task", "#c8a0ff"),
            new Node("did:cast", "u:focus", "questmagic:scroll_kenaz", "minecraft:paper", "Перше слово",
                    "Заклинання злетіло. Комірки фокуса відновлюються, коли поспиш.", "task", "#c8a0ff"),
            new Node("spell:*", "did:cast", "questmagic:scroll_named_sowilo", "minecraft:paper", "Ім'я, що відгукнулось",
                    "Іменне заклинання. Їх дев'ятнадцять, і кожне треба знайти самому.", "goal", "#ffd060"),
            // ---- гліцинія, печаті, трофеї
            new Node("u:petals", "root", "questmagic:wisteria_petals", "minecraft:pink_petals", "Пелюстки гліцинії",
                    "Без гліцинії вівтар мовчить. Введення в Ритуалістику знає рецепти базових печаток.", "task", "#ffe08a"),
            new Node("seal:*", "u:petals", "questmagic:seal_thurisaz", "minecraft:paper", "Гліцинія відповіла",
                    "Перша печать. Вона не згоряє, а відпочиває.", "goal", "#ffe08a"),
            new Node("u:trophy", "u:petals", "questmagic:comp_lady_rose", "minecraft:poppy", "Трофей сили",
                    "Трофей сильної істоти може освятити сувій на вівтарі.", "task", "#ffe08a"),
            new Node("hallow:*", "u:trophy", "questmagic:comp_valk_feather", "minecraft:feather", "Освячений сувій",
                    "Сувій пам'ятає, кого перемогли заради нього. Заряди тануть з кожним кастом.", "challenge", "#ffe08a"));

    private final Magic m;

    Codex(Magic m) {
        this.m = m;
    }

    static NamespacedKey keyOf(Node n) {
        String path = n.key().equals("root") ? "root" : n.key().replace(":*", "_any").replace(':', '_');
        return new NamespacedKey("questglyphs", "codex/" + path);
    }

    private static JsonObject text(String s, String color) {
        JsonObject o = new JsonObject();
        o.addProperty("text", s);
        if (color != null) {
            o.addProperty("color", color);
        }
        return o;
    }

    private JsonObject json(Node n) {
        JsonObject root = new JsonObject();
        if (n.parent() != null) {
            root.addProperty("parent", keyOf(find(n.parent())).toString());
        }
        JsonObject crit = new JsonObject();
        JsonObject done = new JsonObject();
        done.addProperty("trigger", "minecraft:impossible");
        crit.add("done", done);
        root.add("criteria", crit);
        JsonObject d = new JsonObject();
        JsonObject icon = new JsonObject();
        icon.addProperty("id", n.vanilla());
        if (m.getConfig().getBoolean("use-item-models", true)) {
            JsonObject comp = new JsonObject();
            comp.addProperty("minecraft:item_model", n.icon());
            icon.add("components", comp);
        }
        d.add("icon", icon);
        d.add("title", text(n.title(), n.color()));
        d.add("description", text(n.desc(), "#d8d0e8"));
        d.addProperty("frame", n.frame());
        d.addProperty("show_toast", n.parent() != null);
        d.addProperty("announce_to_chat", false);
        d.addProperty("hidden", false);
        if (n.parent() == null) {
            d.addProperty("background", "questmagic:gui/codex_bg");
        }
        root.add("display", d);
        JsonArray req = new JsonArray();
        JsonArray one = new JsonArray();
        one.add("done");
        req.add(one);
        root.add("requirements", req);
        return root;
    }

    private static Node find(String key) {
        for (Node n : NODES) {
            if (n.key().equals(key)) {
                return n;
            }
        }
        throw new IllegalArgumentException(key);
    }

    /** Завантажити дерево в сервер (батьки перші). */
    @SuppressWarnings("deprecation")
    void load() {
        // текст міг змінитися з оновленням плагіна: прибираємо старі (діти перші) і вантажимо заново
        for (int i = NODES.size() - 1; i >= 0; i--) {
            NamespacedKey k = keyOf(NODES.get(i));
            try {
                if (Bukkit.getAdvancement(k) != null) {
                    Bukkit.getUnsafe().removeAdvancement(k);
                }
            } catch (RuntimeException ignored) {
                // старе лишається - нове нижче його не перезапише, але й не зламає
            }
        }
        int ok = 0;
        for (Node n : NODES) {
            NamespacedKey k = keyOf(n);
            try {
                if (Bukkit.getAdvancement(k) == null) {
                    Bukkit.getUnsafe().loadAdvancement(k, json(n).toString());
                }
                ok++;
            } catch (RuntimeException ex) {
                m.plugin.getLogger().warning("Codex: " + k + " - " + ex.getMessage());
            }
        }
        m.plugin.getLogger().info("Codex: " + ok + "/" + NODES.size() + " advancements");
    }

    private static boolean matches(String nodeKey, Set<String> known) {
        if (nodeKey.endsWith(":*")) {
            String pre = nodeKey.substring(0, nodeKey.length() - 1);
            for (String k : known) {
                if (k.startsWith(pre)) {
                    return true;
                }
            }
            return false;
        }
        return known.contains(nodeKey);
    }

    /** Видати все, що гравець уже відкрив (корінь - разом із першим вузлом). */
    void sync(Player p, Set<String> known) {
        List<Node> grant = new ArrayList<>();
        for (Node n : NODES) {
            if (n.parent() != null && matches(n.key(), known)) {
                grant.add(n);
            }
        }
        // корінь видається завжди: так вкладка є з першого входу, а перші кроки видно як мету
        award(p, find("root"));
        for (Node n : grant) {
            // батьківські вузли теж, щоб гілка не висіла в повітрі
            Node cur = n;
            while (cur != null && cur.parent() != null) {
                award(p, cur);
                cur = find(cur.parent());
            }
        }
    }

    private void award(Player p, Node n) {
        Advancement a = Bukkit.getAdvancement(keyOf(n));
        if (a == null) {
            return;
        }
        AdvancementProgress pr = p.getAdvancementProgress(a);
        if (!pr.isDone()) {
            pr.awardCriteria("done");
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
            if (e.getPlayer().isOnline()) {
                sync(e.getPlayer(), m.guides.knownSet(e.getPlayer()));
            }
        }, 40L);
    }
}
