package ua.questglyphs;

import java.util.Locale;

/** Магічні фокуси: комірки за рівнями, час касту (тіки) і особливість. */
enum Focus {
    WOOD("wood", "Суха Гілка", "&#9c8a72", new int[]{3, 0, 0}, 40,
            "Стартовий фокус: мертва гілка, перевʼязана ниткою."),
    COPPER("copper", "Мідний Кинджал", "&#d9824a", new int[]{3, 1, 0}, 24,
            "Свіжа мідь: блискавка до +20%.|Патина робить кров дешевшою: Наутіз до 1 серця.|Сота в правій руці воскує кинджал, сокира очищує патину."),
    AMETHYST("amethyst", "Кістяний Скіпетр", "&d", new int[]{4, 2, 0}, 30,
            "Аметистова жеода в кістці відкриває заклинання 2 рівня."),
    FROST("frost", "Амулет Блукача", "&b", new int[]{3, 2, 0}, 30,
            "Лід триває на 50% довше.|Хто стріляє в тебе, сам сповільнюється."),
    ASH("ash", "Кадило Згарища", "&c", new int[]{3, 2, 1}, 35,
            "Вогонь +25% шкоди."),
    SILENCE("silence", "Ехо-Ліхтар", "&3", new int[]{4, 2, 1}, 25,
            "Беззвучний каст, Крок Тіні без кулдауну.|Моби не чують тебе далі ніж за 8 блоків."),
    WANDERER("wanderer", "Око Краю на Жердині", "&5", new int[]{4, 3, 1}, 30,
            "Ворота Кроку вдвічі швидше.|Вогонь і лава телепортують тебе геть, як ендермена."),
    MASTER("master", "Гримуар Заклинателя", "&e", new int[]{4, 3, 2}, 20,
            "Раз на хвилину просте заклинання без комірки.|Дика магія без штрафу сили."),
    FLINT("flint", "Кремнієвий Ніж", "&#a83232", new int[]{3, 2, 1}, 30,
            "Призов: духи живуть на 50% довше, +30% здоровʼя, кулдаун -25%.|Інші заклинання слабші на 20%.|Удар ножем по своєму духу приносить його в жертву.");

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
