package ua.questglyphs;

import java.util.Locale;

/** Магічні фокуси: комірки за рівнями, час касту (тіки) і особливість. */
enum Focus {
    WOOD("wood", "Деревʼяний жезл", "&6", new int[]{3, 0, 0}, 40, "Стартовий фокус."),
    COPPER("copper", "Мідний жезл", "&6", new int[]{4, 0, 0}, 30, "Блискавичні заклинання +20% шкоди."),
    AMETHYST("amethyst", "Аметистовий фокус", "&d", new int[]{4, 2, 0}, 30, "Відкриває заклинання 2 рівня."),
    FROST("frost", "Кулон Інею", "&b", new int[]{3, 2, 0}, 30, "Крижані заклинання тривають на 50% довше."),
    ASH("ash", "Жезл Попелу", "&c", new int[]{3, 2, 1}, 35, "Вогняні заклинання +25% шкоди."),
    SILENCE("silence", "Сфера Тиші", "&5", new int[]{4, 2, 1}, 25, "Беззвучний каст, Крок Тіні без кулдауну."),
    WANDERER("wanderer", "Посох Мандрівника", "&9", new int[]{4, 3, 1}, 30, "Кулдаун Воріт Кроку вдвічі менший."),
    MASTER("master", "Фокус Майстра Основ", "&e", new int[]{4, 3, 2}, 20, "Раз на хвилину просте заклинання без комірки.");

    final String id;
    final String title;
    final String color;
    final int[] slots;
    final int castTicks;
    final String perk;

    Focus(String id, String title, String color, int[] slots, int castTicks, String perk) {
        this.id = id;
        this.title = title;
        this.color = color;
        this.slots = slots;
        this.castTicks = castTicks;
        this.perk = perk;
    }

    int slots(int level) {
        return level >= 1 && level <= 3 ? slots[level - 1] : 0;
    }

    static Focus of(String id) {
        if (id == null) {
            return null;
        }
        String k = id.trim().toLowerCase(Locale.ROOT);
        for (Focus f : values()) {
            if (f.id.equals(k)) {
                return f;
            }
        }
        return null;
    }
}
