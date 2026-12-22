package ua.questglyphs;

import java.util.Locale;
import org.bukkit.Material;

/**
 * Компоненти заклинань. Стихійні - звичайні ванільні предмети (беруться з Сумочки або просто з інвентаря).
 * Трофеї іллагерів - власні предмети для іменних заклинань 3 рівня і сильного призову.
 */
enum Comp {
    AMETHYST("amethyst", "Уламок аметисту", "&d", Material.AMETHYST_SHARD),
    BLAZE("blaze", "Блейз-порох", "&6", Material.BLAZE_POWDER),
    BLUE_ICE("blue_ice", "Синій лід", "&b", Material.BLUE_ICE),
    COPPER("copper", "Мідний злиток", "&#e07a4a", Material.COPPER_INGOT),
    PRISMARINE("prismarine", "Уламок призмарину", "&3", Material.PRISMARINE_SHARD),
    GLOW_INK("glow_ink", "Світне чорнило", "&e", Material.GLOW_INK_SAC),
    PHANTOM("phantom", "Мембрана фантома", "&7", Material.PHANTOM_MEMBRANE),
    FLINT("flint", "Кремінь", "&8", Material.FLINT),
    WIND("wind", "Вітряний заряд", "&f", Material.WIND_CHARGE),

    BANNER_SHRED("banner_shred", "Обривок Зловісного Прапора", "&#c8c8c8", null,
            "Зірваний з прапора капітана розбійників."),
    VINDICATOR_BLOOD("vindicator_blood", "Кров Поборника", "&4", null,
            "Темна, густа, ще тепла."),
    WITCH_BREW("witch_brew", "Відьмина Настоянка", "&#9a5ac8", null,
            "Пляшечка з полиці відьми. Краще не нюхати."),
    VEX_WING("vex_wing", "Крило Векса", "&#a8c8e8", null,
            "Тремтить, ніби досі хоче летіти."),
    EVOKER_FANG("evoker_fang", "Ікло Заклинателя", "&#e8dcb0", null,
            "Зуб із пащі, що виростала з-під землі."),
    RAVAGER_HORN("ravager_horn", "Ріг Спустошувача", "&#8a7a62", null,
            "Важкий, як таран."),
    MARA_HAZE("mara_haze", "Сірий Серпанок", "&#b8b6c8", null,
            "Клапоть чужого сну. Холодний на дотик."),
    MARA_HAIR("mara_hair", "Волосина Мари", "&#8a86a0", null,
            "Довга й чорна. Сама заплітається в косу."),
    STORM_LINK("storm_link", "Ланка Грозового Ланцюга", "&#ffe680", null,
            "Мідна, досі тріщить іскрами."),
    STORM_CLOUD("storm_cloud", "Клапоть Грозової Хмари", "&#9aa6c0", null,
            "Мокрий, важкий і тихо гуркоче."),
    LADY_ROSE("lady_rose", "Червона Троянда Дівчати", "&#ff4a5e", null,
            "Не в'яне. Колеться, якщо тримати не так."),
    LOST_LANTERN("lost_lantern", "Ліхтар Заблудлого", "&#bfe8ff", null,
            "Замість вогню - крижинка. Світить тим, хто шукає дорогу."),
    VALK_FEATHER("valk_feather", "Пір'їна Валькірії", "&#ffe08a", null,
            "Тепла, ніби з самого сонця. Легшає, коли падаєш.");

    final String id;
    final String title;
    final String color;
    /** Ванільний предмет, що і є компонентом; null для трофеїв. */
    final Material vanilla;
    final String flavor;

    Comp(String id, String title, String color, Material vanilla) {
        this(id, title, color, vanilla, null);
    }

    Comp(String id, String title, String color, Material vanilla, String flavor) {
        this.id = id;
        this.title = title;
        this.color = color;
        this.vanilla = vanilla;
        this.flavor = flavor;
    }

    boolean trophy() {
        return vanilla == null;
    }

    static Comp of(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT);
        for (Comp c : values()) {
            if (c.id.equals(k)) {
                return c;
            }
        }
        return null;
    }

    static Comp ofMaterial(Material m) {
        for (Comp c : values()) {
            if (c.vanilla != null && c.vanilla == m) {
                return c;
            }
        }
        return null;
    }
}
