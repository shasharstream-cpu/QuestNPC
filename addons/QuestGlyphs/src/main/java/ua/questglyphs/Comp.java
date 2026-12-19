package ua.questglyphs;

import java.util.Locale;

/** Цінні компоненти: лежать у Сумочці компонентів і витрачаються сильними заклинаннями. */
enum Comp {
    AMETHYST_DUST("amethyst_dust", "Аметистовий пил", "&d"),
    FROST_HEART("frost_heart", "Крижане серце", "&b"),
    STONE_CORE("stone_core", "Камʼяне ядро", "&7"),
    RIFT_DUST("rift_dust", "Пил Розлому", "&e"),
    PHOENIX_ASH("phoenix_ash", "Попіл Фенікса", "&c"),
    TIME_SAND("time_sand", "Пісок Часу", "&6"),
    GUARDIAN_HEART("guardian_heart", "Серце Стража", "&f"),
    VOID_FEATHER("void_feather", "Перо Безодні", "&5");

    final String id;
    final String title;
    final String color;

    Comp(String id, String title, String color) {
        this.id = id;
        this.title = title;
        this.color = color;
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
}
