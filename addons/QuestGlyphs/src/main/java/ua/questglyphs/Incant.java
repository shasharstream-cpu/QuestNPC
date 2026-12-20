package ua.questglyphs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Color;

/**
 * Заклинання, складене з сигілів пергаменту.
 * Іменне: набір точно збігся з рецептом {@link Spell}. Призов: є Отала. Дике: не одна Стихія або кілька Форм.
 * Інакше - граматика: Стихія + (Форма) + (Сили).
 */
record Incant(List<Sigil> sigils, Spell named, Sigil element, Sigil form, Set<Sigil> powers, boolean wild,
              int level, Map<Comp, Integer> comps, int cooldown, String title, String problem) {

    boolean has(Sigil s) {
        return powers.contains(s);
    }

    boolean summon() {
        return named == null && !wild && has(Sigil.OTHALA);
    }

    double castMul() {
        return has(Sigil.DAGAZ) ? 0.5 : 1.0;
    }

    boolean bloodCost() {
        return has(Sigil.NAUDIZ);
    }

    Color color() {
        if (named != null) {
            return Color.fromRGB(Integer.parseInt(named.hex.substring(1), 16));
        }
        return element != null ? element.color() : Color.fromRGB(0xb07aff);
    }

    String tag() {
        return named != null ? "&" + named.hex : element != null ? element.tag() : "&d";
    }

    static Incant of(List<Sigil> list, Focus focus) {
        List<Sigil> elements = new ArrayList<>();
        List<Sigil> forms = new ArrayList<>();
        Set<Sigil> powers = EnumSet.noneOf(Sigil.class);
        for (Sigil s : list) {
            switch (s.role) {
                case ELEMENT -> elements.add(s);
                case FORM -> forms.add(s);
                case POWER -> powers.add(s);
            }
        }
        Spell named = Spell.match(list);
        int level = Math.max(1, list.size());
        Sigil element = elements.isEmpty() ? null : elements.get(0);
        Sigil form = forms.isEmpty() ? null : forms.get(0);
        boolean wild = named == null && (elements.size() > 1 || forms.size() > 1);
        String problem = null;
        if (named == null && elements.isEmpty()) {
            problem = "&cПотрібен сигіл Стихії (Кеназ, Іса, Турисаз, Лагуз, Совіло, Перто, Альгіз, Райдо).";
        }
        Map<Comp, Integer> comps = new EnumMap<>(Comp.class);
        int cd;
        String title;
        if (named != null) {
            if (named.comp != null) {
                comps.put(named.comp, named.compAmount);
            }
            cd = named.cooldown;
            if (named == Spell.SHADOW_STEP && focus == Focus.SILENCE) {
                cd = 0;
            }
            if (named == Spell.STEP_GATE && focus == Focus.WANDERER) {
                cd /= 2;
            }
            title = named.title;
        } else if (wild) {
            cd = 3;
            title = "Дика магія";
        } else if (element != null && powers.contains(Sigil.OTHALA)) {
            if (!powers.contains(Sigil.FEHU)) {
                comps.put(element.comp, 1);
            }
            if (powers.contains(Sigil.URUZ)) {
                comps.put(Comp.VEX_WING, 1);
            }
            cd = powers.contains(Sigil.URUZ) ? 120 : 60;
            if (focus == Focus.FLINT) {
                cd = cd * 3 / 4;
            }
            title = Effects.summonName(element, powers.contains(Sigil.URUZ)) + (form != null ? " · " + Effects.summonRole(form) : "");
            for (Sigil p : powers) {
                if (p != Sigil.OTHALA && p != Sigil.URUZ) {
                    title += " · " + p.word;
                }
            }
        } else {
            if (level >= 2 && !powers.contains(Sigil.FEHU)) {
                comps.merge(Comp.AMETHYST, 1, Integer::sum);
            }
            if (level >= 3 && element != null) {
                comps.merge(element.comp, 1, Integer::sum);
            }
            cd = switch (level) {
                case 1 -> 1;
                case 2 -> 4;
                default -> 12;
            };
            StringBuilder t = new StringBuilder(form != null ? form.word : "Сплеск");
            t.append(' ').append(element != null ? element.word : "магії");
            for (Sigil p : powers) {
                t.append(" · ").append(p.word);
            }
            title = t.toString();
        }
        return new Incant(List.copyOf(list), named, element, form, powers, wild, level, comps, cd, title, problem);
    }

    /** Рядки опису для пергаменту й Столу Заклинача. */
    List<String> lore() {
        List<String> out = new ArrayList<>();
        if (problem != null) {
            out.add(problem);
            return out;
        }
        if (named != null) {
            out.add("&d✦ " + tag() + title + " &8(іменне заклинання)");
            out.add("&7" + named.describe());
        } else if (wild) {
            out.add("&c✦ Дика магія");
            out.add("&7Сигіли не складаються в заклинання: кожна Стихія");
            out.add("&7спрацює окремо й слабше.");
        } else {
            out.add("&f✦ " + tag() + title);
            if (element != null) {
                out.add("&8" + element.describe);
            }
            if (form != null) {
                out.add("&8" + form.describe);
            }
            for (Sigil p : powers) {
                out.add("&8" + p.describe);
            }
        }
        out.addAll(Stats.of(this));
        StringBuilder c = new StringBuilder();
        for (Map.Entry<Comp, Integer> en : comps.entrySet()) {
            c.append(c.isEmpty() ? "" : "&8, ").append(en.getKey().color).append(en.getKey().title).append(" ×").append(en.getValue());
        }
        out.add("&8Комірка " + level + " рівня" + (bloodCost() ? " &c(Наутіз: замість неї 2 серця)" : "")
                + (c.isEmpty() ? "" : "&8, компоненти: " + c) + (cooldown > 1 ? "&8, кулдаун " + MagicItems.fmt(cooldown) : ""));
        return out;
    }
}
