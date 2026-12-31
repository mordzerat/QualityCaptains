package dal.impl.campaign.skills;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.campaign.SectorAPI;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import dal.impl.campaign.skills.milestones.GateChecks;
import dal.impl.campaign.skills.milestones.CaptainsMilestoneEFScript;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import org.lwjgl.util.vector.Vector2f;
import dal.plugins.Prepared;
import data.scripts.plugins.LevelupPluginImpl;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;
import java.util.jar.JarFile;

/** Run through tools/build.py with assertions enabled. No campaign, save or renderer is opened. */
public final class QualityCaptainsTest {
    private static final Thread GAME = Thread.currentThread();
    private static GameState state = GameState.CAMPAIGN;
    private static EveryFrameScript campaign;
    private static boolean enabled;
    private static String version;
    private static JSONArray settings;
    private static JSONObject modSettings;
    private static int intelReads;

    private static Object mock(Class<?> type) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            assert Thread.currentThread() == GAME : "Worker accessed the game";
            return switch (method.getName()) {
                case "getCurrentState" -> state;
                case "getGameVersion" -> version;
                case "getInt" -> 0;
                case "getBattleSize" -> 400;
                case "getClock", "getPlayerStats", "getPlayerFleet", "getMemoryWithoutUpdate",
                     "getIntelManager", "getStarSystem" -> mock(method.getReturnType());
                case "convertToDays" -> args[0];
                case "getSkillLevel" -> 1f;
                case "getLocationInHyperspace" -> new Vector2f(13, 21);
                case "getCustomEntitiesWithTag" -> List.of(mock(SectorEntityToken.class));
                case "getIntel" -> { intelReads++; yield List.of(); }
                case "hasTag" -> true; // Hidden system. Adding Intel must never be attempted.
                case "loadCSV" -> settings;
                case "getSkillSpec" -> mock(method.getReturnType());
                case "getLevelupPlugin" -> new LevelupPluginImpl();
                case "getFloat" -> (float) modSettings.getDouble((String) args[0]);
                case "setName", "setAuthor", "setDescription", "setSpriteName", "loadTexture" -> null;
                case "getBoolean" -> type == SettingsAPI.class;
                case "getModManager" -> mock(method.getReturnType());
                case "isModEnabled" -> "xcore".equals(args[0]) && enabled;
                case "getCombatUI", "removeTransientScriptsOfClass" -> null;
                case "isPaused" -> false;
                case "addTransientScript" -> {
                    campaign = (EveryFrameScript) args[0];
                    yield null;
                }
                default -> throw new AssertionError(method);
            };
        });
    }

    private static void checkProgression() {
        var leveling = Global.getSettings().getLevelupPlugin();
        assert leveling.getMaxLevel() == 30;
        for (int level = 16; level <= leveling.getMaxLevel(); level++) {
            assert leveling.getXPForLevel(level) > leveling.getXPForLevel(level - 1) : level;
        }
        System.out.println("PASS player level cap and increasing XP requirements through level 30");
    }

    private static void await(BooleanSupplier ready, Runnable pump) throws Exception {
        for (int i = 0; i < 2000 && !ready.getAsBoolean(); i++) {
            pump.run();
            Thread.sleep(1);
        }
        assert ready.getAsBoolean() : "Missing xCORE callback";
    }

    private static void parity(boolean workers, Runnable pump) throws Exception {
        var ecm = new CombatEffects.Ecm(0.75f, 2f, 1.5f, 0.25f, 1f);
        var nav = new CombatEffects.Nav(1.01f, 0.8f, 1.5f, 2f, 0.75f);
        var effects = CombatEffects.prepare(null, ecm, workers);
        var bonuses = CombatEffects.prepare(null, nav, workers);
        assert CombatEffects.prepare(effects, ecm, workers) == effects;
        if (workers) await(() -> effects.ready() && bonuses.ready(), pump);
        var random = new Random(482);
        for (int i = 0; i < 10101; i++) {
            float p = i <= 100 ? i : random.nextFloat() * 1400f - 200f;
            var e = effects.at(p);
            assert e.turnRate() == 1f - 0.75f * p / 100f;
            assert e.recoil() == 1f + 2f * p / 100f;
            assert e.decay() == 1f - 2f * p / 100f;
            assert e.aim() == 1f - 1.5f * p / 100f;
            assert e.range() == 1f - 0.25f * p / 100f;
            assert e.missile() == 1f - p / 100f;
            var b = bonuses.at(p);
            assert b.shipSpeed() == p * 1.01f * 1.5f && b.shipTurn() == p * 0.8f * 1.5f;
            assert b.fighterSpeed() == p * 1.01f * 2f && b.fighterTurn() == p * 0.8f * 2f;
            assert b.missileSpeed() == p * 1.01f * 0.75f && b.missileTurn() == p * 0.8f * 0.75f;
        }
        var first = CombatEffects.prepare(null, nav, workers);
        var changed = CombatEffects.prepare(first, new CombatEffects.Nav(4, 2, 1, 1, 3), workers);
        assert changed != first && changed.at(7).shipSpeed() == 28;
        pump.run();
        assert !first.ready();
    }

    private static void exerciseWorkers() throws Exception {
        System.setProperty("xcore.status", "off: standalone Jobs API test");
        var plugin = new xcore.XCorePlugin();
        plugin.onGameLoad(true);
        Runnable tick = () -> campaign.advance(0);
        tick.run();
        GateChecks.run(true, tick);
        var scan = new CaptainsMilestoneEFScript();
        scan.advance(3.01f);
        var fieldScan = CaptainsMilestoneEFScript.class.getDeclaredField("pending");
        fieldScan.setAccessible(true);
        var survey = (Prepared<?>) fieldScan.get(scan);
        assert survey != null && survey.queued() && intelReads == 0;
        tick.run();
        scan.advance(0f);
        assert !survey.ready() && survey.queued() && intelReads == 0;
        await(survey::ready, tick);
        scan.advance(0f);
        assert intelReads == 1 && fieldScan.get(scan) == null;
        scan.advance(3.01f);
        for (int i = 0; i < 6; i++) scan.advance(0);
        assert intelReads == 2 && fieldScan.get(scan) == null : "late result fallback";
        System.out.println("PASS campaign script consumed gate scan, excluded hidden gate and recovered late work");
        var job = new Prepared<>(true, () -> Thread.currentThread().getName());
        await(job::ready, tick);
        assert !job.resolve().equals(GAME.getName());
        System.out.println("Campaign worker " + job.resolve());
        var stale = new Prepared<>(true, () -> 71);
        assert stale.queued();
        plugin.onDevModeF8Reload();
        assert !stale.ready() && stale.resolve() == 71;
        tick.run();
        for (int i = 0; i < 8; i++) {
            xcore.XCoreJobs.trySubmit("QualityCaptains", () -> 1, v -> {}, e -> {}).orElseThrow();
        }
        var full = new Prepared<>(true, () -> 9);
        assert !full.queued() && full.resolve() == 9;
        state = GameState.COMBAT;
        var status = new xcore.XCoreStatus();
        Runnable fight = () -> status.advance(0f, List.of());
        fight.run();
        parity(true, fight);
        var combatJob = new Prepared<>(true, () -> Thread.currentThread().getName());
        await(combatJob::ready, fight);
        assert !combatJob.resolve().equals(GAME.getName());
        System.out.println("Combat worker " + combatJob.resolve());
        // Exercise both real plugins during their initial HUD delay.
        ShipAPI flagship = (ShipAPI) mock(ShipAPI.class);
        var engine = (CombatEngineAPI) Proxy.newProxyInstance(CombatEngineAPI.class.getClassLoader(),
                new Class<?>[]{CombatEngineAPI.class}, (self, method, args) -> {
                    assert Thread.currentThread() == GAME;
                    return switch (method.getName()) {
                        case "getPlayerShip" -> flagship;
                        case "isPaused" -> false;
                        case "getCombatUI" -> null;
                        default -> throw new AssertionError(method);
                    };
                });
        Global.setCombatEngine(engine);
        fight.run();
        var ew = new CaptainsElectronicWarfareScript();
        var nav = new CaptainsCoordinatedManeuversScript();
        ew.init(engine);
        nav.init(engine);
        for (int i = 0; i < 2; i++) {
            ew.advance(0.01f, List.of());
            nav.advance(0.01f, List.of());
        }
        for (Object script : List.of(ew, nav)) {
            var field = script.getClass().getDeclaredField("effects");
            field.setAccessible(true);
            var table = (CombatEffects<?>) field.get(script);
            await(table::ready, fight);
        }
    }

    public static void main(String[] args) throws Exception {
        version = args[1];
        enabled = Boolean.parseBoolean(args[2]);
        settings = new JSONArray(Files.readString(Path.of(args[3])));
        modSettings = new JSONObject(Files.readString(Path.of(args[4])));
        for (int i = 0; i < settings.length(); i++) {
            var row = settings.getJSONObject(i);
            switch (row.getString("fieldID")) {
                case "BATTLE_NAV_MULT_SPEED" -> row.put("defaultValue", "0.5");
                case "BATTLE_NAV_MULT_MANEUVER" -> row.put("defaultValue", "0.75");
                case "BATTLE_NAV_MULT_MISSILES" -> row.put("defaultValue", "1.5");
            }
        }
        Global.setSettings((SettingsAPI) mock(SettingsAPI.class));
        checkProgression();
        new dal.plugins.Captains_ModPlugin().onApplicationLoad();
        assert dal.plugins.Captains_Utils.getBool("qc_installed");
        assert CaptainsCoordinatedManeuversScript.MULT_SPEED == 0.5f;
        assert CaptainsCoordinatedManeuversScript.MULT_MANEUVER == 0.75f;
        assert CaptainsCoordinatedManeuversScript.MULT_MISSILES == 1.5f;
        System.out.println("PASS application startup with " + settings.length() + " settings before a campaign");
        Global.setSector((SectorAPI) mock(SectorAPI.class));
        Global.setCombatEngine((CombatEngineAPI) mock(CombatEngineAPI.class));
        try (var jar = new JarFile(args[0])) {
            for (var entry : jar.stream().toList()) {
                if (!entry.getName().endsWith(".class")) continue;
                String name = entry.getName().replace('/', '.').replace(".class", "");
                var type = Class.forName(name, false, QualityCaptainsTest.class.getClassLoader());
                type.getDeclaredMethods();
                type.getDeclaredConstructors();
            }
        }
        parity(false, () -> {});
        if (enabled) exerciseWorkers();
        else GateChecks.run(false, () -> {});
        System.out.println("PASS class linkage, combat formulas, gate distances, fallback. xCORE=" + enabled);
    }
}
