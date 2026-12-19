package ua.questglyphs;

import java.util.Locale;
import org.bukkit.Color;
import org.bukkit.Material;

/**
 * 24 сигіли Гліфів Сили (старший футарк). Заклинання складається з сигілів на пергаменті:
 * Стихія (що робить) + Форма (як летить) + Сила (як підсилити). Рівень = кількість сигілів.
 */
enum Sigil {
    // --- Стихії
    KENAZ("kenaz", "Кеназ", "Kenaz", "смолоскип", Role.ELEMENT, "#ff9a3a", Material.BLAZE_POWDER, Comp.PHOENIX_ASH, "вогню", "Вогонь: підпалює."),
    ISA("isa", "Іса", "Isa", "лід", Role.ELEMENT, "#8fe0ff", Material.PACKED_ICE, Comp.FROST_HEART, "льоду", "Лід: сповільнює й морозить."),
    THURISAZ("thurisaz", "Турисаз", "Thurisaz", "велетень, грім", Role.ELEMENT, "#fff06a", Material.LIGHTNING_ROD, Comp.RIFT_DUST, "блискавки", "Блискавка: більше шкоди, розряд."),
    LAGUZ("laguz", "Лагуз", "Laguz", "вода, потік", Role.ELEMENT, "#5af0d8", Material.PRISMARINE_CRYSTALS, Comp.TIME_SAND, "води", "Вода: лікує своїх, відштовхує ворогів."),
    SOWILO("sowilo", "Совіло", "Sowilo", "сонце", Role.ELEMENT, "#fff4a0", Material.GLOWSTONE_DUST, Comp.GUARDIAN_HEART, "світла", "Світло: підсвічує, нежить отримує подвійну шкоду."),
    PERTHRO("perthro", "Перто", "Perthro", "таємниця", Role.ELEMENT, "#b07aff", Material.INK_SAC, Comp.VOID_FEATHER, "тіні", "Тінь: засліплює й послаблює."),
    ALGIZ("algiz", "Альгіз", "Algiz", "захист", Role.ELEMENT, "#d8ccb0", Material.IRON_INGOT, Comp.STONE_CORE, "каменю", "Камінь: оглушує, захищає."),
    RAIDHO("raidho", "Райдо", "Raidho", "дорога", Role.ELEMENT, "#d8f4ff", Material.FEATHER, Comp.AMETHYST_DUST, "вітру", "Вітер: сильно відкидає."),
    // --- Форми
    ANSUZ("ansuz", "Ансуз", "Ansuz", "слово богів", Role.FORM, "#e4eef8", Material.ARROW, null, "Снаряд", "Снаряд летить туди, куди дивишся."),
    EIHWAZ("eihwaz", "Ейваз", "Eihwaz", "тис", Role.FORM, "#e4eef8", Material.SPRUCE_SAPLING, null, "Коло", "Хвиля навколо тебе."),
    INGWAZ("ingwaz", "Інгваз", "Ingwaz", "насіння", Role.FORM, "#e4eef8", Material.WHEAT_SEEDS, null, "Стіна", "Стіна перед тобою на кілька секунд."),
    EHWAZ("ehwaz", "Ехваз", "Ehwaz", "кінь", Role.FORM, "#e4eef8", Material.LEATHER, null, "Ривок", "Ривок уперед, зачіпаючи всіх на шляху."),
    MANNAZ("mannaz", "Манназ", "Mannaz", "людина", Role.FORM, "#e4eef8", Material.BONE, null, "Оберіг", "Благословення стихії на себе."),
    GEBO("gebo", "Гебо", "Gebo", "дар", Role.FORM, "#e4eef8", Material.POPPY, null, "Дар", "Благословення стихії на гравця в погляді."),
    TIWAZ("tiwaz", "Тейваз", "Tiwaz", "Тюр, воїн", Role.FORM, "#e4eef8", Material.IRON_SWORD, null, "Промінь", "Миттєвий промінь крізь усіх на лінії."),
    JERA("jera", "Йера", "Jera", "рік, врожай", Role.FORM, "#e4eef8", Material.WHEAT, null, "Пастка", "Пастка на землі: спрацьовує, коли поруч ворог."),
    // --- Сили
    URUZ("uruz", "Уруз", "Uruz", "тур, міць", Role.POWER, "#ffd060", Material.BEEF, null, "посилене", "Сильніше: +60% шкоди і дії."),
    DAGAZ("dagaz", "Дагаз", "Dagaz", "світанок", Role.POWER, "#ffd060", Material.CLOCK, null, "швидке", "Каст удвічі швидший."),
    FEHU("fehu", "Феху", "Fehu", "багатство", Role.POWER, "#ffd060", Material.EMERALD, null, "ощадне", "Не потребує Аметистового пилу."),
    HAGALAZ("hagalaz", "Хагалаз", "Hagalaz", "град", Role.POWER, "#ffd060", Material.SNOWBALL, null, "розривне", "Розрив: ціль відкидає, +2 шкоди."),
    NAUDIZ("naudiz", "Наутіз", "Naudiz", "нужда", Role.POWER, "#ffd060", Material.FLINT, null, "кровне", "Не витрачає комірку, але коштує 2 серця."),
    OTHALA("othala", "Отала", "Othala", "спадок, рід", Role.POWER, "#ffd060", Material.BONE_BLOCK, null, "призов", "Призов: замість удару кличе духа стихії."),
    BERKANO("berkano", "Беркана", "Berkano", "береза", Role.POWER, "#ffd060", Material.BIRCH_SAPLING, null, "тривале", "Дія триває вдвічі довше."),
    WUNJO("wunjo", "Вуньо", "Wunjo", "радість", Role.POWER, "#ffd060", Material.CAKE, null, "множинне", "Більше цілей, снарядів чи духів.");

    enum Role {
        ELEMENT("Стихія", "&b"), FORM("Форма", "&f"), POWER("Сила", "&6");

        final String title;
        final String color;

        Role(String title, String color) {
            this.title = title;
            this.color = color;
        }
    }

    final String id;
    final String title;
    final String latin;
    final String meaning;
    final Role role;
    final String hex;
    final Material reagent;
    /** Стихія: цінний компонент для 3 рівня й призову. */
    final Comp comp;
    /** Стихія: родовий відмінок («вогню»); Форма: назва («Коло»); Сила: прикметник («посилене»). */
    final String word;
    final String describe;

    Sigil(String id, String title, String latin, String meaning, Role role, String hex, Material reagent, Comp comp, String word, String describe) {
        this.id = id;
        this.title = title;
        this.latin = latin;
        this.meaning = meaning;
        this.role = role;
        this.hex = hex;
        this.reagent = reagent;
        this.comp = comp;
        this.word = word;
        this.describe = describe;
    }

    Color color() {
        return Color.fromRGB(Integer.parseInt(hex.substring(1), 16));
    }

    String tag() {
        return "&#" + hex.substring(1);
    }

    static Sigil of(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT);
        for (Sigil s : values()) {
            if (s.id.equals(k)) {
                return s;
            }
        }
        return null;
    }
}
