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

    /** Гравець сам щось відкрив: це дописується в його довідник. */
    void learn(Player p, String what, String id) {
        java.util.LinkedHashSet<String> k = knownOf(p);
        if (k.add(what + ":" + id)) {
            p.getPersistentDataContainer().set(known(), PersistentDataType.STRING, String.join(";", k));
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
                StringBuilder sb = new StringBuilder("&5" + inc.title() + "\n\n&0Сигіли:");
                for (Sigil s : list) {
                    sb.append("\n- ").append(s.title).append(" &8(").append(s.role.title).append(")&0");
                }
                List<String> lore = inc.lore();
                if (!lore.isEmpty()) {
                    sb.append("\n\n&8").append(strip(lore.get(0)));
                }
                out.add(sb.toString());
            } else if (k == Kind.GLYPH && what.equals("flow")) {
                Flow f = Flow.of(id);
                if (f != null) {
                    out.add("&3" + f.title + "\n&8" + (f.weapon ? "гліф зброї" : "гліф броні") + "\n\n&0I: " + strip(f.describe(1))
                            + "\n\n&8У фокусі: " + strip(Hallow.focusDescribe(f, 1)));
                }
            } else if (k == Kind.RITUAL && what.equals("seal")) {
                Seals.Def d = Seals.def(id);
                if (d != null) {
                    StringBuilder sb = new StringBuilder("&6" + d.title() + "\n\n&0");
                    for (java.util.Map.Entry<String, Integer> en : d.recipe().entrySet()) {
                        sb.append(en.getValue()).append("× ").append(Seals.ingName(en.getKey())).append("\n");
                    }
                    sb.append("\n&8").append(strip(d.does()));
                    out.add(sb.toString());
                }
            } else if (k == Kind.RITUAL && what.equals("hallow")) {
                Comp tr = Comp.of(id);
                if (tr != null) {
                    out.add("&6Освячення: " + Hallow.title(tr) + "\n\n&0Трофей: " + tr.title + "\n\n&8" + Hallow.describe(tr) + ".");
                }
            }
        }
        return out;
    }

    private static String strip(String s) {
        return s.replaceAll("&#[0-9a-fA-F]{6}", "").replaceAll("&[0-9a-fk-orA-FK-OR]", "");
    }

    void open(Player p, Kind k) {
        List<Component> pages = new ArrayList<>();
        for (String pg : pages(k)) {
            pages.add(MagicItems.text(pg));
        }
        List<String> mine = found(p, k);
        pages.add(MagicItems.text(switch (k) {
            case SPELL -> "&5&lТвої відкриття\n\n&0Тут з'являються іменні заклинання, які ти вписав сам.";
            case GLYPH -> "&3&lТвої гліфи\n\n&0Тут з'являються Потоки, які ти вже врізав у свої речі.";
            case RITUAL -> "&6&lТвої обряди\n\n&0Тут з'являються печаті й освячення, які ти здійснив сам.";
        } + (mine.isEmpty() ? "\n\n&8Поки що порожньо." : "\n\n&8Записів: " + mine.size() + ".")));
        for (String pg : mine) {
            pages.add(MagicItems.text(pg));
        }
        p.openBook(Book.book(MagicItems.text(k.title), MagicItems.text("&7Майстри"), pages));
    }

    private static List<String> pages(Kind k) {
        return switch (k) {
            case SPELL -> List.of(
                    "&5&lКнига Заклинача\n\n&0Заклинання пишуть сигілами на пергаменті, а випускають через фокус.\n\n&8Гортай далі.",
                    "&5Сигіли\n\n&0Є три роди:\n&3Стихія&0 - що саме б'є (вогонь, лід, блискавка...).\n&0Форма - як летить (снаряд, коло, стіна...).\n&6Сила&0 - як змінюється (сильніше, довше, швидше...).",
                    "&5Пергамент\n\n&0На пергамент вміщується три сигіли. Стихія плюс форма вже дають заклинання, сила - приправа.\n\nДеякі поєднання мають власні імена й діють по-особливому.",
                    "&5Стіл Заклинача\n\n&0ПКМ сигілом - покласти сигіл.\nПКМ пергаментом - покласти пергамент.\nПКМ стилусом - вписати.\nПКМ порожньою рукою - що вийде.\nШифт+ПКМ - забрати все.",
                    "&5Каст\n\n&0Фокус в одній руці, сувій у другій. Затисни ПКМ фокусом, поки коло не замкнеться, і відпусти.\n\nВідпустив зарано - заклинання зірветься.",
                    "&5Фокуси\n\n&0Кожен фокус має комірки для заклинань 1, 2 і 3 рівня й свою швидкість. Комірки відновлюються з відпочинком.\n\nКоли комірок нема, каст бере енергію з аметистів.",
                    "&5Bedrock\n\n&0Сувій в основній руці, фокус у лівій чи в хотбарі. Один клік - і каст набирається сам, поки сувій у руці.",
                    "&5Порада\n\n&0Не всі поєднання записані в книгах. Пробуй, дивись, що показує стіл, і веди власні нотатки.");
            case GLYPH -> List.of(
                    "&3&lНотатки Різьбяра Гліфів\n\n&0Гліфи - застиглі Потоки. Вони врізаються в гнізда речей і змінюють їх назавжди.",
                    "&3Гнізда\n\n&0Залізні й золоті речі мають гніздо, діамантові й незеритові зброї - два, речі з підземель - найбільше.\n\nФокус мага має одне гніздо, Гримуар - два.",
                    "&3Зброя і броня\n\n&0Гліфи зброї діють у руці, гліфи броні - коли вона вдягнена.\n\nУ фокус лягає будь-який: гліф зброї спрацьовує, коли влучає заклинання, гліф броні захищає мага після касту.",
                    "&3Стіл гліфів\n\n&0Ліворуч кладеш річ, праворуч гліф, натискаєш на гніздо.\n\n&4Гліф не виймається:&0 новий знищує старий.",
                    "&3Злиття\n\n&0Три однакові гліфи I дають гліф II.\nТри однакові гліфи II і Сяючий аметист дають гліф III.",
                    "&3Енергія\n\n&0Вставка й кожне спрацювання гліфа беруть енергію з аметистів у тебе в сумці чи в шкатулці.\n\nЗаряджені аметисти потроху витікають, Сяючі - повільніше.",
                    "&3Порада\n\n&0Числовий Потік складається з кількох речей, решта діє за найвищим рівнем. Не клади все в одне.");
            case RITUAL -> List.of(
                    "&6&lВведення в Ритуалістику\n\n&0Ритуал - це розмова з гліцинією. Без неї вівтар мовчить.",
                    "&6Вівтар\n\n&0Ставиться поруч із гліцинією (до 10 блоків).\nПКМ предметом - покласти один.\nШифт+ПКМ - увесь стос.\nПКМ порожньою рукою - що лежить.\nШифт+ПКМ порожньою - забрати.",
                    "&6Обряд\n\n&0Коли все розкладено, ПКМ стилусом. Якщо гліцинія впізнає поєднання - народиться печать, якщо ні - лише дим і підказка.",
                    "&6Пробудження\n\n&0Перший обряд будить саму гліцинію. Дари для неї світлі й рідкісні: те, що згадується в легендах про її насіння.",
                    "&6Печаті\n\n&0Печать - згорнуте заклинання, яке не потребує фокуса. Більшість мають перезарядку, печаті виклику згорають, щойно покличуть.",
                    "&6Освячення\n\n&0Поклади на вівтар сувій із сигілами й трофей переможеної істоти, ПКМ стилусом.\n\nОсвячення має заряди: один каст - один заряд. На сувої не більше двох.",
                    "&6Трофеї\n\n&0Троянда - шипи.\nЛіхтар - холод.\nПір'їна - сонячне вістря.\nКлапоть хмари - відлуння удару.\n\nІнші трофеї мовчать... поки що.",
                    "&6Порада\n\n&0Рецепти печатей не записують: їх передають пошепки. Слухай гліцинію - вона іноді підказує.");
        };
    }

    static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Kind k : Kind.values()) {
            out.add(k.id.toLowerCase(Locale.ROOT));
        }
        return out;
    }
}
