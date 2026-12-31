package dal.impl.campaign.skills.milestones;

import java.util.ArrayList;
import java.util.List;

/** Indices reference the game thread's matching list of unscanned gates. */
record GateSurvey(float x, float y, float range, List<Position> positions) {
    record Position(float x, float y) {}

    GateSurvey {
        positions = List.copyOf(positions);
    }

    boolean includes(float gateX, float gateY) {
        float dx = gateX - x;
        float dy = gateY - y;
        return dx * dx + dy * dy <= range * range;
    }

    List<Integer> nearby() {
        var result = new ArrayList<Integer>();
        for (int i = 0; i < positions.size(); i++) {
            Position gate = positions.get(i);
            if (includes(gate.x, gate.y)) result.add(i);
        }
        return List.copyOf(result);
    }
}
