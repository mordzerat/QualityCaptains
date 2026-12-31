package dal.impl.campaign.skills.milestones;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.GateEntityPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.misc.GateIntel;
import com.fs.starfarer.api.util.IntervalUtil;
import dal.plugins.Captains_Utils;
import dal.plugins.Prepared;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;

public class CaptainsMilestoneEFScript implements EveryFrameScript {
	// Never serialize a task, its callback or its list of live gate references.
	private transient Prepared<List<Integer>> pending;
	private transient List<SectorEntityToken> gates;
	private transient GateSurvey survey;
	private transient int remainingFrames;
	private float days = 0;
	protected IntervalUtil trackerMain = new IntervalUtil(7f, 7f);
	protected IntervalUtil trackerUnbound = new IntervalUtil(3f, 3f);
	protected IntervalUtil trackerUnderground = new IntervalUtil(30f, 30f);
	
	public boolean isDone() {
		return false;
	}

	public boolean runWhilePaused() {
		return false;
	}

	public void advance(float amount) {
		
		if (pending != null && (pending.ready() || !pending.queued() || --remainingFrames <= 0)) finishSurvey();
		days = Global.getSector().getClock().convertToDays(amount);
		
		trackerMain.advance(days);
		trackerUnbound.advance(days);
		trackerUnderground.advance(days);
		
		if (trackerMain.intervalElapsed()) {
			Captains_Utils.checkMilestones();
		}
		if (trackerUnderground.intervalElapsed()) {
			if (Global.getSector().getPlayerStats().getSkillLevel("captains_underworld") > 0) {
				if (Global.getSector().getPlayerFaction().getRepInt(Factions.PIRATES) <= (CaptainsUnderworld.MAX_REP)) {
					Global.getSector().getPlayerFaction().adjustRelationship(Factions.PIRATES, (CaptainsUnderworld.REP_RATE)/100f);
				}
			}
			if (Global.getSector().getPlayerStats().getSkillLevel("captains_starfarer") > 0) {
				Global.getSector().getPlayerStats().addStoryPoints(1);
			}
		}

		if (trackerUnbound.intervalElapsed() && hasUnbound()) {
			if (pending != null) finishSurvey();
			startSurvey();
		}
	}

	private boolean hasUnbound() {
		return Global.getSector().getPlayerStats().getSkillLevel(CaptainsUnbound.skillID) > 0;
	}

	private void startSurvey() {
		CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
		if (fleet == null) return;
		var origin = fleet.getLocationInHyperspace();
		if (origin == null) return;
		var candidates = new ArrayList<SectorEntityToken>();
		var positions = new ArrayList<GateSurvey.Position>();
		for (var gate : Global.getSector().getCustomEntitiesWithTag(Tags.GATE)) {
			if (gate.getMemoryWithoutUpdate().getBoolean(GateEntityPlugin.GATE_SCANNED)) continue;
			var point = gate.getLocationInHyperspace();
			if (point == null) continue;
			candidates.add(gate);
			positions.add(new GateSurvey.Position(point.x, point.y));
		}
		if (candidates.isEmpty()) return;
		gates = candidates;
		survey = new GateSurvey(origin.x, origin.y, CaptainsUnbound.range, positions);
		boolean enabled = Global.getSettings().getModManager().isModEnabled("xcore");
		pending = new Prepared<>(enabled, survey::nearby);
		// Dispatch and delivery occur on different xCORE ticks, in either script order.
		remainingFrames = 6;
		if (!pending.queued()) finishSurvey();
	}

	// Never block or retain a cancelled request indefinitely across a battle or reload.
	private void finishSurvey() {
		var task = pending;
		var candidates = gates;
		var snapshot = survey;
		pending = null;
		gates = null;
		survey = null;
		if (!hasUnbound() || Global.getSector().getPlayerFleet() == null || CaptainsUnbound.range != snapshot.range()) {
			task.cancel();
			return;
		}
		var indices = task.resolve();
		if (indices.isEmpty()) return;
		var manager = Global.getSector().getIntelManager();
		var known = Collections.newSetFromMap(new IdentityHashMap<SectorEntityToken, Boolean>());
		for (var intel : manager.getIntel(GateIntel.class)) {
			if (intel instanceof GateIntel entry) known.add(entry.getGate());
		}
		for (int index : indices) {
			var gate = candidates.get(index);
			var system = gate.getStarSystem();
			if (system == null || system.hasTag(Tags.THEME_HIDDEN) || system.hasTag(Tags.THEME_SPECIAL)) continue;
			if (gate.getMemoryWithoutUpdate().getBoolean(GateEntityPlugin.GATE_SCANNED)) continue;
			var point = gate.getLocationInHyperspace();
			if (point != null && snapshot.includes(point.x, point.y) && known.add(gate)) {
				manager.addIntel(new GateIntel(gate));
			}
		}
	}
}
