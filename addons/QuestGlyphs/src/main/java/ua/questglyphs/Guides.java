package ua.questglyphs;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Довідники: Книга Заклинача, Нотатки Різьбяра Гліфів, Введення в Ритуалістику.
 * ПКМ відкриває книгу. Сторінки складаються щоразу заново, тож текст оновлюється разом із плагіном.
 * Рецептів печатей і заклинань тут немає: їх гравці шукають самі.
 */
final class Guides implements Listener {
    enum Kind {
        SPELL("spell", "&#c8a0ffКнига Заклинача", "&7Сигіли, пергаменти, фокуси й каст."),
        GLYPH("glyph", "&#5cf0d8Нотатки Різьбяра Гліфів", "&7Гліфи, гнізда, злиття й енергія."),
        RITUAL("ritual", "&#ffe08aВведення в Ритуалістику", "&7Вівтар, гліцинія, печаті й освячення.");

        final String id;
        final String title;
        final String sub;

        Kind(String id, String title, String sub) {
            this.id = id;
            this.title = title;
            this.sub = sub;
        }

        static Kind of(String s) {
            for (Kind k : values()) {
                if (k.id.equalsIgnoreCase(s)) {
                    return k;
                }
            }
            return null;
        }
    }

    private final Magic m;

    Guides(Magic m) {
        this.m = m;
        recipe(Kind.SPELL, Material.LAPIS_LAZULI, Material.AMETHYST_SHARD);
        recipe(Kind.GLYPH, Material.ECHO_SHARD);
        recipe(Kind.RITUAL, Material.PINK_PETALS, Material.AMETHYST_SHARD);
    }

    private void recipe(Kind k, Material... extra) {
        NamespacedKey key = new NamespacedKey(m.plugin, "guide_" + k.id);
        Bukkit.removeRecipe(key);
        ShapelessRecipe r = new ShapelessRecipe(key, item(k));
        r.addIngredient(Material.BOOK);
        for (Material x : extra) {
            r.addIngredient(x);
        }
        Bukkit.addRecipe(r);
    }

    ItemStack item(Kind k) {
        ItemStack it = new ItemStack(Material.BOOK);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(MagicItems.text(k.title));
        meta.lore(List.of(MagicItems.text(k.sub), MagicItems.text("&8ПКМ - читати.")));
        meta.setEnchantmentGlintOverride(true);
        meta.setMaxStackSize(1);
        if (m.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", "guide_" + k.id));
        }
        meta.getPersistentDataContainer().set(m.items.type, PersistentDataType.STRING, "guide");
        meta.getPersistentDataContainer().set(m.items.id, PersistentDataType.STRING, k.id);
        it.setItemMeta(meta);
        return it;
    }

    Kind kindOf(ItemStack it) {
        return m.items.is(it, "guide") ? Kind.of(m.items.idOf(it)) : null;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRead(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Kind k = kindOf(e.getItem());
        if (k == null) {
            return;
        }
        e.setCancelled(true);
        open(e.getPlayer(), k);
    }

    // ================================================================== відкриття гравця

    private NamespacedKey known() {
        return new NamespacedKey(m.plugin, "guide_known");
    }

    private java.util.LinkedHashSet<String> knownOf(Player p) {
        String raw = p.getPersistentDataContainer().get(known(), PersistentDataType.STRING);
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (raw != null && !raw.isBlank()) {
            out.addAll(java.util.Arrays.asList(raw.split(";")));
        }
        return out;
    }

    java.util.Set<String> knownSet(Player p) {
        return knownOf(p);
    }

    /** Тихий крок прогресу (перший каст тощо): лише дерево досягнень і нові сторінки. */
    void mark(Player p, String key) {
        java.util.LinkedHashSet<String> k = knownOf(p);
        java.util.Set<String> before = new java.util.HashSet<>(k);
        if (k.add(key)) {
            p.getPersistentDataContainer().set(known(), PersistentDataType.STRING, String.join(";", k));
            announce(p, before, k);
            if (m.codex != null) {
                m.codex.sync(p, k);
            }
        }
    }

    /** Гравець сам щось відкрив: це дописується в його довідник. */
    void learn(Player p, String what, String id) {
        java.util.LinkedHashSet<String> k = knownOf(p);
        java.util.Set<String> before = new java.util.HashSet<>(k);
        if (k.add(what + ":" + id)) {
            p.getPersistentDataContainer().set(known(), PersistentDataType.STRING, String.join(";", k));
            announce(p, before, k);
            if (m.codex != null) {
                m.codex.sync(p, k);
            }
            Kind book = switch (what) {
                case "spell" -> Kind.SPELL;
                case "flow" -> Kind.GLYPH;
                default -> Kind.RITUAL;
            };
            p.sendMessage(MagicItems.text("&8✎ Записано в «" + net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                    .serialize(MagicItems.text(book.title)) + "»."));
        }
    }

    static String sigilKey(List<Sigil> list) {
        List<String> ids = new ArrayList<>();
        for (Sigil s : list) {
            ids.add(s.id);
        }
        return String.join(",", ids);
    }

    private List<String> found(Player p, Kind k) {
        List<String> out = new ArrayList<>();
        for (String e : knownOf(p)) {
            int c = e.indexOf(':');
            if (c < 0) {
                continue;
            }
            String what = e.substring(0, c);
            String id = e.substring(c + 1);
            if (k == Kind.SPELL && what.equals("spell")) {
                List<Sigil> list = new ArrayList<>();
                for (String x : id.split(",")) {
                    Sigil s = Sigil.of(x);
                    if (s != null) {
                        list.add(s);
                    }
                }
                if (list.isEmpty()) {
                    continue;
                }
                Incant inc = Incant.of(list, null);
                StringBuilder sb = new StringBuilder(head(k, inc.title()) + "&0Сигіли:");
                for (Sigil s : list) {
                    sb.append("\n{s:").append(s.id).append("} ").append(s.title).append(" &8(").append(s.role.title).append(")&0");
                }
                List<String> lore = inc.lore();
                if (!lore.isEmpty()) {
                    sb.append("\n\n&8").append(strip(lore.get(0)));
                }
                out.add(sb.toString());
            } else if (k == Kind.GLYPH && what.equals("flow")) {
                Flow f = Flow.of(id);
                if (f != null) {
                    out.add(head(k, f.title) + "{g:" + f.id + "} &8" + (f.weapon ? "гліф зброї" : "гліф броні") + "\n\n&0I: " + strip(f.describe(1))
                            + "\n\n&8У фокусі: " + strip(Hallow.focusDescribe(f, 1)));
                }
            } else if (k == Kind.RITUAL && what.equals("seal")) {
                Seals.Def d = Seals.def(id);
                if (d != null) {
                    StringBuilder sb = new StringBuilder(head(k, strip(d.title()).replace("Печать Виклику Дівчати Трояндового Куща", "Виклик Дівчати"))
                            + "{p:" + d.id() + "} &0");
                    for (java.util.Map.Entry<String, Integer> en : d.recipe().entrySet()) {
                        sb.append(en.getValue()).append("× ").append(Seals.ingName(en.getKey())).append("\n");
                    }
                    sb.append("\n&8").append(strip(d.does()));
                    out.add(sb.toString());
                }
            } else if (k == Kind.RITUAL && what.equals("hallow")) {
                Comp tr = Comp.of(id);
                if (tr != null) {
                    out.add(head(k, "Освячення") + "{t:" + tr.id + "} &0&l" + Hallow.title(tr) + "&r\n\n&0Трофей: " + tr.title + "\n\n&8" + Hallow.describe(tr) + ".");
                }
            }
        }
        return out;
    }

    private static String strip(String s) {
        return s.replaceAll("&#[0-9a-fA-F]{6}", "").replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }


    // ================================================================== прогрес: розділи відкриваються самі

    private static boolean unlocked(java.util.Set<String> known, String key) {
        if (key == null) {
            return true;
        }
        if (key.endsWith(":*")) {
            String pre = key.substring(0, key.length() - 1);
            for (String k : known) {
                if (k.startsWith(pre)) {
                    return true;
                }
            }
            return false;
        }
        return known.contains(key);
    }

    /** Що гравець уже тримав у руках: раз на 5 с дивимось інвентар. */
    void startScan() {
        Bukkit.getScheduler().runTaskTimer(m.plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                scan(p);
            }
        }, 100L, 100L);
    }

    private void scan(Player p) {
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (ItemStack it : p.getInventory().getContents()) {
            if (it == null || it.isEmpty()) {
                continue;
            }
            Sigil sg = m.items.sigilOf(it);
            if (sg != null) {
                found.add("u:sigil");
                found.add("u:sigil:" + sg.id);
            } else if (m.items.is(it, "parchment")) {
                found.add("u:parchment");
            } else if (m.items.focusOf(it) != null) {
                found.add("u:focus");
            } else if (m.plugin.gear.glyphOf(it) != null) {
                found.add("u:glyph");
            } else if (m.plugin.energy.isAmethyst(it)) {
                found.add("u:charged");
            } else if (m.wisteria.isPetals(it)) {
                found.add("u:petals");
            } else if (m.items.compOf(it) != null && Hallow.TROPHIES.contains(m.items.compOf(it))) {
                found.add("u:trophy");
            }
        }
        if (found.isEmpty()) {
            return;
        }
        java.util.LinkedHashSet<String> k = knownOf(p);
        java.util.Set<String> before = new java.util.HashSet<>(k);
        if (!k.addAll(found)) {
            return;
        }
        p.getPersistentDataContainer().set(known(), PersistentDataType.STRING, String.join(";", k));
        announce(p, before, k);
        if (m.codex != null) {
            m.codex.sync(p, k);
        }
    }

    /** «Побачив і зрозумів»: що нового відкрилось у книгах після цього кроку. */
    private void announce(Player p, java.util.Set<String> before, java.util.Set<String> now) {
        List<String> news = new ArrayList<>();
        Kind first = null;
        for (Kind k : Kind.values()) {
            for (Section sec : sections(k, now)) {
                if (sec.unlock() != null && unlocked(now, sec.unlock()) && !unlocked(before, sec.unlock())) {
                    news.add(accent(k) + "«" + sec.name() + "»&7 у " + strip(k.title));
                    first = first == null ? k : first;
                }
            }
            if (k == Kind.RITUAL) {
                for (Seals.Def d : Seals.ALL) {
                    String key = sealKey(d);
                    if (key != null && now.contains(key) && !before.contains(key) && !Seals.summon(d)) {
                        news.add("&#9a6410рецепт «" + strip(d.title()) + "»&7 у " + strip(k.title));
                        first = first == null ? k : first;
                    }
                }
            }
        }
        if (news.isEmpty()) {
            return;
        }
        p.playSound(p.getLocation(), org.bukkit.Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
        p.playSound(p.getLocation(), org.bukkit.Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.8f, 1.3f);
        for (String n : news) {
            Component line = MagicItems.text("&#ffe08a✦ &7Нова сторінка: " + n + ". ");
            if (owns(p, first)) {
                line = line.append(MagicItems.text("&e[читати]").clickEvent(
                        net.kyori.adventure.text.event.ClickEvent.runCommand("/magic read " + first.id)));
            }
            p.sendMessage(line);
        }
        p.sendActionBar(MagicItems.text("&#ffe08a✦ У книзі з'явилась нова сторінка"));
    }

    boolean owns(Player p, Kind k) {
        if (k == null) {
            return false;
        }
        for (ItemStack it : p.getInventory().getContents()) {
            if (kindOf(it) == k) {
                return true;
            }
        }
        return false;
    }

    /** Ключ, який відкриває рецепт печаті: тримати в руках її сигіл. */
    private static String sealKey(Seals.Def d) {
        for (String ing : d.recipe().keySet()) {
            if (ing.startsWith("sigil:")) {
                return "u:sigil:" + ing.substring(6);
            }
        }
        return null;
    }

    /** Ванільні предмети з рецептів печаток: картинки з текстур самого клієнта (tools/gen_books.py, U+E300..). */
    static final List<String> VANILLA = List.of("paper", "gold_ingot", "feather", "ender_pearl", "ink_sac", "sweet_berries",
            "phantom_membrane", "fermented_spider_eye", "bone_meal", "wheat_seeds", "glow_berries", "iron_sword",
            "copper_block", "black_wool", "rooted_dirt", "moss_block", "hanging_roots", "lightning_rod", "petals");

    private static String ingIcon(String key) {
        if (key.startsWith("sigil:")) {
            return "{s:" + key.substring(6) + "}";
        }
        return VANILLA.contains(key) ? "{v:" + key + "}" : "";
    }

    private List<String> sealPages(Kind k, java.util.Set<String> known) {
        List<String> out = new ArrayList<>();
        out.add(head(k, "Рецепти печаток") + "&0Усі печаті народжуються на вівтарі з паперу, пелюсток гліцинії, сигіла і свого.\n\n"
                + "&8&oРецепт розгадується, щойно потримаєш у руках сигіл печаті.");
        for (Seals.Def d : Seals.ALL) {
            if (Seals.summon(d)) {
                continue;
            }
            String key = sealKey(d);
            String title = strip(d.title());
            if (key != null && !known.contains(key)) {
                Sigil sg = Sigil.of(key.substring("u:sigil:".length()));
                out.add(head(k, "???") + "{p:" + d.id() + "} &8Печать ще не розгадана.\n\n&8&oПідказка: потримай у руках сигіл "
                        + (sg == null ? "" : sg.title) + ".");
                continue;
            }
            StringBuilder sb = new StringBuilder(head(k, title.replace("Печать ", "")) + "{p:" + d.id() + "} &8" + strip(d.does()) + "\n");
            for (java.util.Map.Entry<String, Integer> en : d.recipe().entrySet()) {
                sb.append("\n").append(ingIcon(en.getKey())).append(" &0").append(en.getValue()).append("× ").append(Seals.ingName(en.getKey()));
            }
            out.add(sb.toString());
        }
        return out;
    }

    // ================================================================== вигляд

    private static final net.kyori.adventure.key.Key FONT = net.kyori.adventure.key.Key.key("questmagic", "book");
    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("\\{(\\w+)(?::(\\w+))?\\}");
    private static final List<String> SIGILS = List.of("kenaz", "isa", "thurisaz", "laguz", "sowilo", "perthro", "algiz", "raidho",
            "ansuz", "eihwaz", "ingwaz", "ehwaz", "mannaz", "gebo", "tiwaz", "jera",
            "uruz", "dagaz", "fehu", "hagalaz", "naudiz", "othala", "berkano", "wunjo");
    private static final List<String> FLOWS = List.of("entropy", "progression", "gravity", "regression", "storm", "frost", "glide", "journey",
            "adhesion", "detonation", "impulse", "echo", "lightness", "current", "light", "shadow", "time");
    private static final List<String> TROPHY_IDS = List.of("lady_rose", "lost_lantern", "valk_feather", "storm_cloud");
    private static final List<String> SEAL_IDS = List.of("thurisaz", "raidho", "perthro", "algiz", "wisteria", "isa", "ehwaz", "jera", "ingwaz", "rose");

    /** Код символу картинки у шрифті questmagic:book (див. tools/gen_books.py) або -1. */
    private static int glyph(String kind, String id, Kind book) {
        int i;
        return switch (kind) {
            case "s" -> (i = SIGILS.indexOf(id)) < 0 ? -1 : 0xE200 + i;
            case "g" -> (i = FLOWS.indexOf(id)) < 0 ? -1 : 0xE240 + i;
            case "t" -> (i = TROPHY_IDS.indexOf(id)) < 0 ? -1 : 0xE280 + i;
            case "p" -> (i = SEAL_IDS.indexOf(id)) < 0 ? -1 : 0xE2A0 + i;
            case "v" -> (i = VANILLA.indexOf(id)) < 0 ? -1 : 0xE300 + i;
            case "div" -> 0xE2C0 + book.ordinal();
            case "big" -> 0xE2C8 + book.ordinal();
            default -> -1;
        };
    }

    /** Рядок з &-кольорами і {s:id} {g:id} {t:id} {p:id} {div} {big} у сторінку. Bedrock - без картинок. */
    private Component render(String src, Kind book, boolean icons) {
        Component out = Component.empty();
        java.util.regex.Matcher mt = TOKEN.matcher(src);
        int last = 0;
        String color = "&0";
        while (mt.find()) {
            String before = src.substring(last, mt.start());
            out = out.append(MagicItems.text(color + before));
            color = lastColor(color + before);
            int code = glyph(mt.group(1), mt.group(2), book);
            if (code > 0 && icons) {
                out = out.append(Component.text(String.valueOf((char) code)).font(FONT)
                        .color(net.kyori.adventure.text.format.NamedTextColor.WHITE));
            } else if (mt.group(1).equals("div")) {
                out = out.append(MagicItems.text("&8 ─────────────"));
            }
            last = mt.end();
        }
        out = out.append(MagicItems.text(color + src.substring(last)));
        return out;
    }

    private static String lastColor(String s) {
        java.util.regex.Matcher c = java.util.regex.Pattern.compile("&#[0-9a-fA-F]{6}|&[0-9a-fA-F]").matcher(s);
        String last = "&0";
        while (c.find()) {
            last = c.group();
        }
        return last;
    }

    /** Розділ книги: назва для змісту і його сторінки. */
    private record Section(String name, String unlock, String hint, List<String> pages) {
        Section(String name, List<String> pages) {
            this(name, null, null, pages);
        }
    }

    void open(Player p, Kind k) {
        boolean icons = m.plugin.bedrock == null || !m.plugin.bedrock.isBedrock(p);
        java.util.Set<String> known = knownOf(p);
        List<Section> all = sections(k, known);
        List<Section> secs = new ArrayList<>();
        List<Section> locked = new ArrayList<>();
        for (Section sec : all) {
            (unlocked(known, sec.unlock()) ? secs : locked).add(sec);
        }
        List<String> mine = found(p, k);
        List<String> minePages = new ArrayList<>();
        minePages.add(head(k, switch (k) {
            case SPELL -> "Твої відкриття";
            case GLYPH -> "Твої гліфи";
            case RITUAL -> "Твої обряди";
        }) + (switch (k) {
            case SPELL -> "&0Іменні заклинання, які ти вписав сам.";
            case GLYPH -> "&0Потоки, які ти вже врізав у свої речі.";
            case RITUAL -> "&0Печаті й освячення, які ти здійснив сам.";
        }) + (mine.isEmpty() ? "\n\n&8&oПоки що порожньо. Сторінки заповнюються самі." : "\n\n&8Записів: " + mine.size() + "."));
        minePages.addAll(mine);
        secs.add(new Section(mine.isEmpty() ? "Твої відкриття" : "Твої відкриття (" + mine.size() + ")", minePages));

        List<Component> pages = new ArrayList<>();
        String accent = accent(k);
        // титул
        pages.add(render("\n          {big}\n\n\n\n" + accent + "&l" + strip(k.title) + "\n{div}\n&8&o" + strip(k.sub)
                + "\n\n&8Відкрито розділів: &0" + (all.size() - locked.size()) + "/" + all.size()
                + "\n&8Зміст - на наступній сторінці.", k, icons));
        // зміст: 1 - титул, 2 - зміст, далі розділи; назва розділу клікабельна
        Component toc = render(accent + "&lЗміст\n{div}\n", k, icons);
        int page = 3;
        for (Section sec : secs) {
            toc = toc.append(MagicItems.text(accent + "▸ &0" + sec.name() + "\n")
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.changePage(page))
                    .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(MagicItems.text("&7Сторінка " + page))));
            page += sec.pages().size();
        }
        for (Section sec : locked) {
            toc = toc.append(MagicItems.text("&8▸ ???\n")
                    .hoverEvent(net.kyori.adventure.text.event.HoverEvent.showText(MagicItems.text("&7Щоб відкрити: " + sec.hint() + "."))));
        }
        pages.add(toc);
        for (Section sec : secs) {
            for (String pg : sec.pages()) {
                pages.add(render(pg, k, icons));
            }
        }
        p.openBook(Book.book(MagicItems.text(k.title), MagicItems.text("&7Майстри"), pages));
    }

    private static String accent(Kind k) {
        return switch (k) {
            case SPELL -> "&#6a2fa8";
            case GLYPH -> "&#11746a";
            case RITUAL -> "&#9a6410";
        };
    }

    private static String head(Kind k, String title) {
        return accent(k) + "&l" + title + "\n{div}\n";
    }

    private static List<String> chunk(Kind k, String title, List<String> rows, int per) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i += per) {
            StringBuilder sb = new StringBuilder(head(k, title));
            for (int j = i; j < Math.min(rows.size(), i + per); j++) {
                sb.append(rows.get(j)).append("\n");
            }
            out.add(sb.toString());
        }
        return out;
    }

    private static List<String> sigilRows(Sigil.Role role) {
        List<String> out = new ArrayList<>();
        for (Sigil s : Sigil.values()) {
            if (s.role == role) {
                out.add("{s:" + s.id + "} &0&l" + s.title + "&r&8 " + strip(s.describe));
            }
        }
        return out;
    }

    private List<Section> sections(Kind k, java.util.Set<String> known) {
        List<Section> out = new ArrayList<>();
        switch (k) {
            case SPELL -> {
                out.add(new Section("Що таке заклинання", List.of(
                        head(k, "Заклинання") + "&0Заклинання пишуть сигілами на пергаменті, а випускають через фокус.\n\n"
                                + "{s:kenaz} &3Стихія&0 - що б'є.\n{s:ansuz} &0&lФорма&r&0 - як летить.\n{s:uruz} &6Сила&0 - як змінюється.")));
                List<String> sig = new ArrayList<>();
                sig.addAll(chunk(k, "Стихії", sigilRows(Sigil.Role.ELEMENT), 4));
                sig.addAll(chunk(k, "Форми", sigilRows(Sigil.Role.FORM), 4));
                sig.addAll(chunk(k, "Сили", sigilRows(Sigil.Role.POWER), 4));
                out.add(new Section("Сигіли", "u:sigil", "знайди чи скрафти перший сигіл", sig));
                out.add(new Section("Пергамент і Стіл", "u:parchment", "добудь пергамент", List.of(
                        head(k, "Пергамент") + "&0На пергамент лягає три сигіли. Стихія і форма вже дають заклинання, сила - приправа.\n\n&8&oДеякі поєднання мають власні імена.",
                        head(k, "Стіл Заклинача") + "&0ПКМ сигілом - покласти.\nПКМ пергаментом - покласти.\nПКМ стилусом - вписати.\nПКМ рукою - що вийде.\nШифт+ПКМ - забрати все.")));
                out.add(new Section("Каст і фокуси", "u:focus", "візьми до рук перший фокус", List.of(
                        head(k, "Каст") + "&0Фокус в одній руці, сувій у другій. Затисни ПКМ фокусом, поки коло не замкнеться, і відпусти.\n\n&8Зарано - заклинання зірветься.",
                        head(k, "Фокуси") + "&0Кожен фокус має комірки для заклинань 1, 2 і 3 рівня й свою швидкість. Комірки відновлюються з відпочинком.\n\n&0Немає комірок - каст бере енергію з аметистів.",
                        head(k, "Bedrock") + "&0Сувій в основній руці, фокус у лівій чи в хотбарі. Один клік - і каст набирається сам, поки сувій у руці.")));
            }
            case GLYPH -> {
                out.add(new Section("Гліфи й гнізда", List.of(
                        head(k, "Гліфи") + "&0Гліфи - застиглі Потоки. Вони врізаються в гнізда речей і змінюють їх назавжди.\n\n{g:storm} {g:frost} {g:echo} {g:light}",
                        head(k, "Гнізда") + "&0Залізо й золото - одне гніздо.\nДіамантова зброя - два.\nРечі з підземель - найбільше.\n\n&0Фокус мага - одне, Гримуар - два.")));
                List<String> rows = new ArrayList<>();
                for (Flow f : Flow.values()) {
                    rows.add("{g:" + f.id + "} " + f.color() + "&l" + f.title + "&r&8 " + (f.weapon ? "зброя" : "броня"));
                }
                out.add(new Section("Сімнадцять Потоків", "u:glyph", "знайди перший гліф", chunk(k, "Потоки", rows, 9)));
                out.add(new Section("Стіл гліфів і злиття", "u:glyph", "знайди перший гліф", List.of(
                        head(k, "Стіл гліфів") + "&0Ліворуч кладеш річ, праворуч гліф, натискаєш на гніздо.\n\n&4Гліф не виймається:&0 новий знищує старий.",
                        head(k, "Злиття") + "&0Три однакові гліфи I дають гліф II.\n\nТри однакові гліфи II і Сяючий аметист дають гліф III.")));
                out.add(new Section("Фокус мага", "flow:*", "врізь свій перший гліф", List.of(
                        head(k, "Гліф у фокусі") + "&0Гліф зброї спрацьовує, коли влучає заклинання.\n\nГліф броні захищає мага одразу після касту.\n\n&8Кожне спрацювання бере енергію.")));
                out.add(new Section("Енергія", "u:charged", "зарядь перший аметист", List.of(
                        head(k, "Енергія") + "&0Вставка й кожне спрацювання гліфа беруть енергію з аметистів у сумці чи в шкатулці.\n\n&8Заряджені аметисти потроху витікають, Сяючі - повільніше.")));
            }
            case RITUAL -> {
                out.add(new Section("Вівтар і гліцинія", List.of(
                        head(k, "Вівтар") + "&0Ритуал - розмова з гліцинією. Вівтар живий, лише коли вона росте поруч (до 10 блоків).",
                        head(k, "Як класти") + "&0ПКМ предметом - один.\nШифт+ПКМ - увесь стос.\nПКМ рукою - що лежить.\nШифт+ПКМ рукою - забрати.\n\n&0Потім ПКМ стилусом - обряд.",
                        head(k, "Пробудження") + "&0Перший обряд будить саму гліцинію. Дари для неї світлі й рідкісні.\n\n&8&oПро них шепочуть легенди про її насіння.")));
                out.add(new Section("Печаті", "u:petals", "зріж пелюстки гліцинії", List.of(
                        head(k, "Печаті") + "{p:thurisaz} {p:isa} {p:jera} {p:rose}\n\n&0Печать - згорнуте заклинання без фокуса. Більшість мають перезарядку, печаті виклику згорають.\n\n&8&oРецепти передають пошепки.")));
                out.add(new Section("Рецепти печаток", "u:petals", "зріж пелюстки гліцинії", sealPages(k, known)));
                out.add(new Section("Освячення сувоїв", "u:trophy", "здобудь трофей сильної істоти", List.of(
                        head(k, "Освячення") + "&0Сувій із сигілами й трофей на вівтар, ПКМ стилусом.\n\nОдин каст - один заряд. На сувої не більше двох освячень.",
                        head(k, "Трофеї") + "{t:lady_rose} &#c01e3c&lТерен&r&8 шипи\n\n{t:lost_lantern} &#2a7aa0&lІній&r&8 холод\n\n{t:valk_feather} &#a87a10&lСонячне вістря&r&8 світло\n\n{t:storm_cloud} &#56607a&lВідлуння&r&8 повтор удару")));
            }
        }
        return out;
    }

    static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Kind k : Kind.values()) {
            out.add(k.id.toLowerCase(Locale.ROOT));
        }
        return out;
    }
}
