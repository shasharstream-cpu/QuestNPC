package ua.questglyphs;

import java.util.ArrayList;
import java.util.List;

/**
 * Цифри заклинання для опису сувою: шкода, радіус, тривалість. Повторює числа з {@link Effects}
 * без бонусів фокусів (вони залежать від того, чим кастують).
 */
final class Stats {
    private Stats() {
    }

    static String dmg(double d) {
        return "&c⚔ Шкода: &f" + Flow.f(d) + " &8(" + Flow.f(d / 2) + "❤)";
    }

    private static String sec(double s) {
        return Flow.f(s) + " с";
    }

    static List<String> of(Incant inc) {
        List<String> out = new ArrayList<>();
        if (inc.problem() != null) {
            return out;
        }
        if (inc.named() != null) {
            named(inc.named(), out);
            return out;
        }
        if (inc.wild()) {
            out.add("&c⚔ Кожна Стихія б'є окремо: &f1,8 &8(60% сили, шкода снаряда)");
            return out;
        }
        Sigil el = inc.element();
        double dur = inc.has(Sigil.BERKANO) ? 2 : 1;
        if (inc.summon()) {
            boolean strong = inc.has(Sigil.URUZ);
            out.add("&a☠ Дух: &f" + Effects.summonName(el, strong) + (inc.has(Sigil.WUNJO) ? " &8(+1 дух)" : ""));
            out.add("&7Живе &f" + sec(30 * dur) + (strong ? "&7, більший і з подвійним здоровʼям" : ""));
            if (inc.form() != null) {
                out.add("&7Роль: &f" + Effects.summonRole(inc.form()));
            }
            return out;
        }
        double mul = inc.has(Sigil.URUZ) ? 1.6 : 1.0;
        double elMul = switch (el) {
            case ISA -> 0.8;
            case THURISAZ -> 1.2;
            case LAGUZ -> 0.6;
            case RAIDHO -> 0.5;
            default -> 1.0;
        };
        boolean multi = inc.has(Sigil.WUNJO);
        double rend = inc.has(Sigil.HAGALAZ) ? 2 : 0;
        Sigil form = inc.form();
        if (form == Sigil.MANNAZ || form == Sigil.GEBO) {
            out.add("&b✚ Баф" + (form == Sigil.GEBO ? (multi ? " усім гравцям у радіусі 8" : " союзнику під прицілом") : " на себе")
                    + ": &f" + buff(el, mul > 1.3, dur));
            if (rend > 0) {
                out.add("&7Шипи на &f" + sec(10 * dur) + "&7: нападник отримує 2 шкоди й відкидання");
            }
            return out;
        }
        double base = form == null ? 3 : switch (form) {
            case ANSUZ, TIWAZ -> 5;
            case EIHWAZ, EHWAZ -> 4;
            case INGWAZ -> 2;
            case JERA -> 6;
            default -> 3;
        };
        double d = base * mul * elMul + rend;
        String shape = form == null ? "снаряд, 14 блоків" : switch (form) {
            case ANSUZ -> multi ? "3 снаряди віялом, 24 блоки" : "снаряд, 24 блоки";
            case EIHWAZ -> "коло довкола тебе, радіус " + (multi ? "7,5" : "5");
            case INGWAZ -> "стіна " + (multi ? 11 : 7) + " блоків на " + sec(8 * dur) + ", б'є кожні 0,5 с";
            case EHWAZ -> "ривок, б'є всіх на шляху";
            case TIWAZ -> multi ? "промінь, перескакує ще на 2 цілі" : "промінь";
            case JERA -> "пастка, радіус " + (multi ? "4,5" : "3");
            default -> "";
        };
        out.add(dmg(d) + (el == Sigil.SOWILO ? " &8(×2 по нежиті)" : ""));
        out.add("&7Форма: &f" + shape);
        String effect = switch (el) {
            case KENAZ -> "підпал на " + sec(3 * dur);
            case ISA -> "сповільнення II на " + sec(3 * dur) + " і мороз";
            case THURISAZ -> "розряд блискавки";
            case LAGUZ -> "відштовхує ворогів" + (form == Sigil.EIHWAZ ? ", лікує своїх" : "");
            case SOWILO -> "підсвічування на " + sec(5 * dur);
            case PERTHRO -> "сліпота на " + sec(2 * dur) + ", слабкість на " + sec(4 * dur);
            case ALGIZ -> "оглушення на " + sec(1.5 * dur);
            default -> "сильне відкидання";
        };
        out.add("&7Ефект: &f" + effect + (rend > 0 ? ", розрив з відкиданням" : ""));
        return out;
    }

    private static String buff(Sigil el, boolean strong, double dur) {
        String lvl = strong ? " II" : "";
        return switch (el) {
            case KENAZ -> "вогнестійкість " + sec(30 * dur) + ", сила" + lvl + " " + sec(10 * dur);
            case ISA -> "опір" + lvl + " " + sec(15 * dur);
            case THURISAZ -> "швидкість" + (strong ? " III" : " II") + " і поспіх" + lvl + " " + sec(15 * dur);
            case LAGUZ -> "регенерація" + lvl + " " + sec(8 * dur) + ", дихання під водою";
            case SOWILO -> "нічне бачення, поглинання" + lvl + " " + sec(20 * dur);
            case PERTHRO -> "невидимість " + sec(10 * dur);
            case ALGIZ -> "опір" + (strong ? " III" : " II") + " " + sec(10 * dur);
            default -> "стрибок, повільне падіння, швидкість " + sec(20 * dur);
        };
    }

    private static void named(Spell s, List<String> out) {
        switch (s) {
            case SHADOW_STEP -> out.add("&7Телепорт до 8 блоків у напрямку погляду");
            case LIGHT -> out.add("&7Світлий вогник над головою на &f5 хв");
            case MEND -> out.add("&a✚ Лікує: &f12 &8(6❤) &7гравця під прицілом або себе");
            case WEB -> out.add("&7Павутина: сповільнення V на &f3 с");
            case ECHO -> out.add("&7Підсвічує всіх істот у радіусі &f20 &7на &f10 с");
            case FROST_GRIP -> out.add("&7Заморожує ворогів у радіусі &f4 &7на &f3 с");
            case BARRIER -> out.add("&7Купол-барʼєр: відкидає й сповільнює ворогів");
            case FIRE_WALL -> {
                out.add(dmg(3) + " &8кожні 0,5 с");
                out.add("&7Стіна вогню 9 блоків на &f10 с&7, підпал");
            }
            case STONE_SKIN -> out.add("&7Опір II на &f20 с");
            case CHAIN_LIGHTNING -> {
                out.add(dmg(6) + " &8кожній цілі");
                out.add("&7Блискавка перескакує до &f4 &7цілей");
            }
            case FIREBALL -> {
                out.add(dmg(14) + " &8в центрі вибуху");
                out.add("&7Вибух радіусом &f5&7, слабшає до краю");
            }
            case STORM_CALL -> {
                out.add(dmg(8) + " &8за удар, 5 ударів");
                out.add("&7Блискавки б'ють ворогів у радіусі &f12");
            }
            case STARFALL -> {
                out.add(dmg(5) + " &8за зорю, ×2 по нежиті");
                out.add("&f15 &7зір падають на ворогів");
            }
            case SPEAR_RAIN -> {
                out.add(dmg(4) + " &8за спис");
                out.add("&f24 &7крижані списи, сповільнення");
            }
            case SLAM -> {
                out.add(dmg(8) + " &8+ 4 хвилею довкола");
                out.add("&7Підкидає ціль і з силою кидає об землю");
            }
            case REPULSE -> {
                out.add(dmg(3));
                out.add("&7Відкидає всіх у радіусі &f8");
            }
            case TIME_RIFT -> out.add("&7Сповільнення IV, втома і слабкість у радіусі &f8 &7на &f6 с");
            case GUARDIAN -> out.add("&7Залізний голем-вартовий на &f30 с");
            case STEP_GATE -> out.add("&7Портал у точку, куди дивишся");
        }
    }
}
