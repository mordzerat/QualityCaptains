package dal.impl.campaign.skills;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.BattleObjectiveAPI;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.combat.DeployedFleetMemberAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.impl.campaign.ids.BattleObjectives;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.input.InputEventAPI;

public class CaptainsCoordinatedManeuversScript extends BaseEveryFrameCombatPlugin {
	public static final Object KEY_STATUS = new Object();
	
	public static float BASE_MAXIMUM = 10;
	public static float PER_BUOY = 5;
	public static float MULT_BUOY = 1f;
	
	public static boolean AFFECTS_SPEED = true;
	public static boolean AFFECTS_MANEUVER = true;
	public static boolean APPLY_TO_SHIPS = true;
	public static boolean APPLY_TO_FIGHTERS = true;
	public static boolean APPLY_TO_MISSILES = true;
	
	public static float MULT_SHIPS = 1.0f;
	public static float MULT_FIGHTERS = 1.0f;
	public static float MULT_MISSILES = 1.0f;
	public static float MULT_SPEED = 1.0f;
	public static float MULT_MANEUVER = 1.0f;
	
	public static final String BONUS_ID = "coord_maneuvers_bonus";
	
	private CombatEffects<CombatEffects.Bonus> effects;
	private boolean workers;
	private CombatEngineAPI engine;
	public void init(CombatEngineAPI engine) {
		this.engine = engine;
		if (effects != null) effects.cancel();
		effects = null;
		workers = Global.getSettings().getModManager().isModEnabled("xcore");
	}
	
	private ShipAPI prevPlayerShip = null;
	private int skipFrames = 0;
	private Set<CombatFleetManagerAPI> needsCleanup = new HashSet<CombatFleetManagerAPI>();
	public void advance(float amount, List<InputEventAPI> events) {
		if (engine == null) return;
		if (engine.isPaused()) return;
		
		
		// if the player changed flagships:
		// skip a few frames to make sure the status ends up on top of the status list
		ShipAPI playerShip = engine.getPlayerShip();
		if (playerShip != prevPlayerShip) {
			prevPlayerShip = playerShip;
			skipFrames = 20;
		}
		
		// Allow the combat jobs API to activate before submitting during the initial HUD delay.
		if (skipFrames != 20) {
			effects = CombatEffects.prepare(effects, new CombatEffects.Nav(MULT_SPEED, MULT_MANEUVER, MULT_SHIPS, MULT_FIGHTERS, MULT_MISSILES), workers);
		}
		if (skipFrames > 0) {
			skipFrames--;
			return;
		}
		
		updateForSide(engine.getFleetManager(0));
		updateForSide(engine.getFleetManager(1));
		
	}
	
	
	private void updateForSide(CombatFleetManagerAPI manager) {
		if (manager == null) return;

//		PersonAPI commander = manager.getFleetCommander();
//		if (commander == null) {
//			cleanUpIfNeeded(manager);
//			return;
//		}
//		float max = BASE_MAXIMUM + commander.getStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_MAX, 0f);
		
		float max = 0f;
		for (PersonAPI commander : manager.getAllFleetCommanders()) {
			max = Math.max(max, BASE_MAXIMUM + commander.getStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_MAX, 0f));
		}
		
		if (max <= 0f) {
			cleanUpIfNeeded(manager);
			return;
		}
		
		boolean buoysOnly = true;
		float total = 0f;
		List<DeployedFleetMemberAPI> deployed = manager.getDeployedCopyDFM();
		for (DeployedFleetMemberAPI member : deployed) {
			if (member.isFighterWing()) continue;
			if (member.isStationModule() || member.getShip() == null) continue;
			
			float curr = member.getShip().getMutableStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_FLAT, 0f);
			total += curr;
		}
		
		if (total > 0) buoysOnly = false;
		
		int numBuoys = 0;
		for (BattleObjectiveAPI obj : engine.getObjectives()) {
			if (obj.getOwner() == manager.getOwner() && BattleObjectives.NAV_BUOY.equals(obj.getType())) {
				total += PER_BUOY * MULT_BUOY;
				numBuoys++;
			}
		}

		
		if (total <= 0f) {
			cleanUpIfNeeded(manager);
			return;
		}
		
		float bonus = Math.min(max, Math.max(0f, total));
		var values = effects.at(bonus);
		String boonTypes = "";
		if (AFFECTS_SPEED && AFFECTS_MANEUVER) boonTypes = "top speed and maneuvering";
		else if (AFFECTS_SPEED) boonTypes = "top speed";
		else if (AFFECTS_MANEUVER) boonTypes = "maneuvering";

		for (DeployedFleetMemberAPI member : deployed) {
			var ship = member.getShip();
			if (ship == null) continue;
			var stats = ship.getMutableStats();
			boolean fighter = ship.isFighter();
			if ((APPLY_TO_FIGHTERS || !member.isFighterWing()) && (fighter ? APPLY_TO_FIGHTERS : APPLY_TO_SHIPS)) {
				if (AFFECTS_SPEED) {
					stats.getMaxSpeed().modifyPercent(BONUS_ID, fighter ? values.fighterSpeed() : values.shipSpeed());
				}
				if (AFFECTS_MANEUVER) {
					float turn = fighter ? values.fighterTurn() : values.shipTurn();
					stats.getTurnAcceleration().modifyPercent(BONUS_ID, turn);
					stats.getAcceleration().modifyPercent(BONUS_ID, turn);
				}
			}
			// Missile modifiers apply independently of the ship and fighter flags.
			if (APPLY_TO_MISSILES) {
				if (AFFECTS_SPEED) stats.getMissileMaxSpeedBonus().modifyPercent(BONUS_ID, values.missileSpeed());
				if (AFFECTS_MANEUVER) {
					stats.getMissileAccelerationBonus().modifyPercent(BONUS_ID, values.missileTurn());
					stats.getMissileMaxTurnRateBonus().modifyPercent(BONUS_ID, values.missileTurn());
					stats.getMissileTurnAccelerationBonus().modifyPercent(BONUS_ID, values.missileTurn());
				}
			}
		}

		needsCleanup.add(manager);
		
		
		if (engine.getPlayerShip() != null && manager.getOwner() == engine.getPlayerShip().getOwner()) {
			//if (engine.getPlayerShip().isShuttlePod()) return;
			
			//float curr = engine.getPlayerShip().getMutableStats().getDynamic().getValue(Stats.COORDINATED_MANEUVERS_FLAT, 0f);
			//if (includeSelf) curr = 0f;

			//float bonus = Math.min(max, Math.max(0f, total - curr)); //moved out of loops
			
			String title = "Coordinated Maneuvers:" + " " + (int) Math.min(max, total) + "%";
			//String data = "+" + (int)bonus + "% top speed (ship: " + (int) curr + "%)";
			String data = "+" + (int)bonus + "% " + boonTypes;
			if (buoysOnly) {
				title = "Nav Buoy";
				if (numBuoys > 1) {
					title += "s";
					title += " (" + numBuoys + ")";
				}
				data = "+" + (int)bonus + "% " + boonTypes;
			}
			String icon = Global.getSettings().getSpriteName("ui", "icon_tactical_coordinated_maneuvers");
			engine.maintainStatusForPlayerShip(KEY_STATUS, icon,
						title, 
						data, false);
		}
	}
	
	protected void cleanUpIfNeeded(CombatFleetManagerAPI manager) {
		if (needsCleanup.contains(manager)) {
			needsCleanup.remove(manager);
			List<DeployedFleetMemberAPI> deployed = manager.getDeployedCopyDFM();
			for (DeployedFleetMemberAPI member : deployed) {
				if (!APPLY_TO_FIGHTERS) { if (member.isFighterWing()) continue; }
				if (member.getShip() == null) continue;
				if (!APPLY_TO_FIGHTERS) { if (member.getShip().isFighter()) continue; }
				if (!APPLY_TO_SHIPS) { if (!member.getShip().isFighter()) continue; }
				
				if (AFFECTS_SPEED) {
					member.getShip().getMutableStats().getMaxSpeed().unmodifyPercent(BONUS_ID);
				}
				if (AFFECTS_MANEUVER) {
					member.getShip().getMutableStats().getTurnAcceleration().unmodifyPercent(BONUS_ID);
					member.getShip().getMutableStats().getAcceleration().unmodifyPercent(BONUS_ID);
				}
			}
			if (APPLY_TO_MISSILES) {
				for (DeployedFleetMemberAPI member : deployed) {
					if (member.getShip() == null) continue;
					if (AFFECTS_SPEED) {
						member.getShip().getMutableStats().getMissileMaxSpeedBonus().unmodifyPercent(BONUS_ID);
					}
					if (AFFECTS_MANEUVER) {
						member.getShip().getMutableStats().getMissileAccelerationBonus().unmodifyPercent(BONUS_ID);
						member.getShip().getMutableStats().getMissileMaxTurnRateBonus().unmodifyPercent(BONUS_ID);
						member.getShip().getMutableStats().getMissileTurnAccelerationBonus().unmodifyPercent(BONUS_ID);
					}
				}
			}
		}
	}
	
	
//	public static PersonAPI getCommander(CombatFleetManagerAPI manager) {
//		List<DeployedFleetMemberAPI> deployed = manager.getDeployedCopyDFM();
//		if (deployed.isEmpty()) return null;
//		
//		PersonAPI defaultCommander = manager.getDefaultCommander();
//		for (DeployedFleetMemberAPI member : deployed) {
//			if (member.isFighterWing()) continue;
//			FleetMemberAPI m = member.getMember();
//			PersonAPI commander = m.getFleetCommanderForStats();
//			if (commander == null && m.getFleetData() != null) {
//				commander = m.getFleetData().getCommander();
//			}
//			if (commander == null) {
//				commander = defaultCommander;
//			}
//			return commander;
//		}
//		return null;
//	}
	

	public void renderInUICoords(ViewportAPI viewport) {
	}

	public void renderInWorldCoords(ViewportAPI viewport) {
	}

}
