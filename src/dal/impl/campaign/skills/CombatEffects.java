package dal.impl.campaign.skills;

import dal.plugins.Prepared;
import java.util.ArrayList;
import java.util.List;

/** Precompute the common whole percentages once per battle or settings change. */
final class CombatEffects<T> {
    interface Formula<T> {
        T at(float percent);
    }

    record Ecm(float turret, float recoil, float aim, float range, float missile) implements Formula<Penalty> {
        public Penalty at(float p) {
            return new Penalty(1f - turret * p / 100f, 1f + recoil * p / 100f,
                    1f - recoil * p / 100f, 1f - aim * p / 100f,
                    1f - range * p / 100f, 1f - missile * p / 100f);
        }
    }

    record Penalty(float turnRate, float recoil, float decay, float aim, float range, float missile) {}

    record Nav(float speed, float maneuver, float ships, float fighters, float missiles) implements Formula<Bonus> {
        public Bonus at(float p) {
            return new Bonus(p * speed * ships, p * maneuver * ships, p * speed * fighters,
                    p * maneuver * fighters, p * speed * missiles, p * maneuver * missiles);
        }
    }

    record Bonus(float shipSpeed, float shipTurn, float fighterSpeed, float fighterTurn,
                 float missileSpeed, float missileTurn) {}

    private static final int LIMIT = 100;
    private final Formula<T> formula;
    private final Prepared<List<T>> table;
    private T last;
    private float lastPercent;

    private CombatEffects(Formula<T> formula, boolean enabled) {
        this.formula = formula;
        table = new Prepared<>(enabled, () -> calculate(formula));
    }

    private static <T> List<T> calculate(Formula<T> formula) {
        var rows = new ArrayList<T>(LIMIT + 1);
        for (int i = 0; i <= LIMIT; i++) rows.add(formula.at(i));
        return List.copyOf(rows);
    }

    static <T> CombatEffects<T> prepare(CombatEffects<T> current, Formula<T> formula, boolean enabled) {
        if (current != null) {
            if (current.formula.equals(formula)) return current;
            current.cancel();
        }
        return new CombatEffects<>(formula, enabled);
    }

    T at(float percent) {
        int index = (int) percent;
        if (index == percent && index >= 0 && index <= LIMIT) return table.resolve().get(index);
        // Keep exact fractional ECCM and custom values outside the normal range.
        if (last == null || lastPercent != percent) {
            last = formula.at(percent);
            lastPercent = percent;
        }
        return last;
    }

    boolean ready() { return table.ready(); }
    void cancel() { table.cancel(); }
}
