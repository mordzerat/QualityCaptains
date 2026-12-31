package dal.impl.campaign.skills.milestones;

import dal.plugins.Prepared;
import java.util.ArrayList;
import java.util.List;

public final class GateChecks {
    public static void run(boolean enabled, Runnable pump) throws Exception {
        var points = new ArrayList<>(List.of(new GateSurvey.Position(13, 14),
                new GateSurvey.Position(10, 10), new GateSurvey.Position(5, 10),
                new GateSurvey.Position(13.001f, 14)));
        var snapshot = new GateSurvey(10, 10, 5, points);
        points.clear();
        var poll = new Prepared<>(true, snapshot::nearby);
        assert poll.queued() == enabled;
        if (enabled) {
            for (int i = 0; i < 2000 && !poll.ready(); i++) {
                pump.run();
                Thread.sleep(1);
            }
            assert poll.ready() : "Gate result never delivered";
        }
        assert poll.resolve().equals(List.of(0, 1, 2));
        var early = new Prepared<>(enabled, snapshot::nearby);
        assert early.resolve().equals(poll.resolve());
        var empty = new GateSurvey(0, 0, 100, List.of());
        assert empty.nearby().isEmpty();
    }
}
