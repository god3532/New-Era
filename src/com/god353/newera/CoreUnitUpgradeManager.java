package com.god353.newera;

import arc.Events;
import arc.graphics.g2d.Draw;
import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.Time;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.Vars;
import mindustry.content.Fx;
import mindustry.content.Items;
import mindustry.entities.units.BuildPlan;
import mindustry.game.EventType;
import mindustry.game.Team;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Sounds;
import mindustry.gen.Unit;
import mindustry.graphics.Drawf;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.io.SaveFileReader;
import mindustry.io.SaveVersion;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.type.UnitType;
import mindustry.world.Build;
import mindustry.world.blocks.ConstructBlock.ConstructBuild;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

public class CoreUnitUpgradeManager {
    private static final String PKT_REQ = "new-era-cunit-req";
    private static final String PKT_SYNC = "new-era-cunit-sync";

    public static final String[] CORE_UNIT_NAMES = {
        "new_era-spark",
        "new_era-valkyrie",
        "new_era-era-prime"
    };

    public static final int BRANCH_COUNT = 5;
    public static final int[] MAX_LEVELS = { 2, 5, 5, 5, 5 };

    public static final String[] BRANCH_NAMES = {
        "Параллельное строительство",
        "Усиление корпуса (HP)",
        "Боевой модуль (Урон)",
        "Скорость строительства",
        "Ускорители (Скорость)"
    };

    public static final float[][] BRANCH_BONUSES = {
        { 1f, 2f, 2f, 2f, 2f },
        { 0.00f, 0.25f, 0.50f, 0.75f, 1.00f },
        { 0.00f, 0.25f, 0.50f, 0.75f, 1.00f },
        { 0.00f, 0.25f, 0.50f, 0.75f, 1.00f },
        { 0.00f, 0.12f, 0.25f, 0.37f, 0.50f }
    };

    private static int[][] levelsByUnitId = new int[0][0];
    private static float[] damageMultByUnitId = new float[0];
    private static boolean[] dualBuildByUnitId = new boolean[0];
    private static UnitBaseStats[] baseStatsById = new UnitBaseStats[0];

    private static boolean hasAnyUpgrade = false;
    private static Team upgradedTeam = Team.sharded;

    private static Item itemSteel, itemBrass, itemCeramics, itemUpgradeChip, itemTacticalChip, itemCombatProcessor;

    public static final Seq<UnitType> managedUnits = new Seq<>(3);
    public static Runnable onNetworkSyncCallback;

    public static class UnitBaseStats {
        public float health;
        public float speed;
        public float buildSpeed;
    }

    public static void init() {
        int totalUnits = Vars.content.units().size;
        levelsByUnitId = new int[totalUnits][BRANCH_COUNT];
        damageMultByUnitId = new float[totalUnits];
        dualBuildByUnitId = new boolean[totalUnits];
        baseStatsById = new UnitBaseStats[totalUnits];

        for (int i = 0; i < totalUnits; i++) {
            Arrays.fill(levelsByUnitId[i], 1);
        }
        Arrays.fill(damageMultByUnitId, 1f);

        itemSteel = modItem("steel", Items.graphite);
        itemBrass = modItem("brass", Items.copper);
        itemCeramics = modItem("aluminoceramics", Items.plastanium);
        itemUpgradeChip = modItem("upgrade-chip", Items.silicon);
        itemTacticalChip = modItem("tactical-chip", Items.phaseFabric);
        itemCombatProcessor = modItem("combat-processor", Items.surgeAlloy);

        buildManagedUnits();
        registerNetworkHandlers();

        Events.on(EventType.WorldLoadEvent.class, e -> resetAll());
        Events.on(EventType.ResetEvent.class, e -> resetAll());

        Events.on(EventType.PlayerJoin.class, e -> {
            if (Vars.net.server() && hasAnyUpgrade && e.player != null && e.player.con != null) {
                Call.clientPacketReliable(e.player.con, PKT_SYNC, serializeAll());
            }
        });

        Events.on(EventType.UnitCreateEvent.class, e -> {
            if (!hasAnyUpgrade || e.unit == null || e.unit.team != upgradedTeam) return;
            int id = e.unit.type.id;
            if (id < baseStatsById.length && baseStatsById[id] != null) {
                float newMaxHp = e.unit.type.health;
                e.unit.maxHealth = newMaxHp;
                e.unit.health = newMaxHp;
            }
        });

        Events.run(EventType.Trigger.update, () -> {
            if (!hasAnyUpgrade) return;

            float dt = Time.delta;

            Groups.bullet.each(b -> {
                if (b.time <= dt && b.data == null && b.team == upgradedTeam && b.owner instanceof Unit u) {
                    int id = u.type.id;
                    if (id < damageMultByUnitId.length && damageMultByUnitId[id] > 1.001f) {
                        b.data = Boolean.TRUE;
                        b.damage *= damageMultByUnitId[id];
                    }
                }
            });

            if (!Vars.state.isPaused()) {
                Groups.unit.each(u -> {
                    if (u.team != upgradedTeam || !u.isBuilding()) return;
                    int id = u.type.id;
                    if (id >= dualBuildByUnitId.length || !dualBuildByUnitId[id]) return;

                    BuildPlan primary = u.buildPlan();
                    if (primary == null) return;

                    BuildPlan secondary = findSecondPlan(u, primary);
                    if (secondary == null || secondary.tile() == null) return;

                    if (!(secondary.tile().build instanceof ConstructBuild)) {
                        if (!secondary.breaking && Build.validPlace(secondary.block, u.team, secondary.x, secondary.y, secondary.rotation, false)) {
                            CoreBuild core = u.core();
                            if (Vars.state.rules.infiniteResources || (core != null && core.items.has(secondary.block.requirements, Vars.state.rules.buildCostMultiplier))) {
                                Build.beginPlace(u, secondary.block, u.team, secondary.x, secondary.y, secondary.rotation, secondary.config);
                            }
                        } else if (secondary.breaking && Build.validBreak(u.team, secondary.x, secondary.y)) {
                            Build.beginBreak(u, u.team, secondary.x, secondary.y);
                        }
                    }

                    if (secondary.tile().build instanceof ConstructBuild cb) {
                        float buildDelta = (u.type.buildSpeed * Vars.state.rules.buildSpeed(u.team) * dt) / Math.max(1f, cb.buildCost);
                        if (secondary.breaking) {
                            cb.deconstruct(u, u.core(), buildDelta);
                        } else {
                            cb.construct(u, u.core(), buildDelta, secondary.config);
                        }
                        secondary.progress = cb.progress;
                        if (!(secondary.tile().build instanceof ConstructBuild)) {
                            u.plans.remove(secondary);
                        }
                    } else if (!secondary.breaking && secondary.tile().block() == secondary.block) {
                        u.plans.remove(secondary);
                    }
                });
            }
        });

        Events.run(EventType.Trigger.draw, () -> {
            if (!hasAnyUpgrade) return;
            float prevZ = Draw.z();

            Groups.unit.each(u -> {
                if (u.team != upgradedTeam || !u.isBuilding()) return;
                int id = u.type.id;
                if (id >= dualBuildByUnitId.length || !dualBuildByUnitId[id]) return;

                BuildPlan primary = u.buildPlan();
                if (primary == null) return;

                BuildPlan secondary = findSecondPlan(u, primary);
                if (secondary != null && secondary.block != null) {
                    if (secondary.tile() != null && secondary.tile().build instanceof ConstructBuild cb) {
                        Draw.draw(Layer.blockBuilding, cb::draw);
                    }

                    Draw.z(Layer.buildBeam);
                    Draw.color(secondary.breaking ? Pal.remove : Pal.accent);
                    Drawf.buildBeam(u.x, u.y, secondary.drawx(), secondary.drawy(), Vars.tilesize * secondary.block.size / 2f);
                }
            });

            Draw.color();
            Draw.z(prevZ);
        });

        SaveVersion.addCustomChunk("new-era-core-unit-upgrades-v1", new SaveFileReader.CustomChunk() {
            public boolean shouldWrite() {
                return hasAnyUpgrade;
            }

            @Override
            public void write(DataOutput stream) throws IOException {
                Writes w = new Writes(stream);
                w.b(upgradedTeam.id);

                int count = 0;
                for (int i = 0; i < managedUnits.size; i++) {
                    if (isUnitUpgraded(managedUnits.get(i).id)) count++;
                }

                w.i(count);
                for (int i = 0; i < managedUnits.size; i++) {
                    UnitType ut = managedUnits.get(i);
                    if (isUnitUpgraded(ut.id)) {
                        w.str(ut.name);
                        for (int b = 0; b < BRANCH_COUNT; b++) {
                            w.b(levelsByUnitId[ut.id][b]);
                        }
                    }
                }
            }

            @Override
            public void read(DataInput stream) throws IOException {
                resetAll();
                Reads r = new Reads(stream);
                upgradedTeam = Team.get(r.ub());
                int count = r.i();
                for (int i = 0; i < count; i++) {
                    String name = r.str();
                    UnitType ut = Vars.content.unit(name);
					if (ut != null && ut.id < levelsByUnitId.length) {
for (int b = 0; b < BRANCH_COUNT; b++) {
int lvl = Mathf.clamp(r.b(), 1, MAX_LEVELS[b]);
levelsByUnitId[ut.id][b] = lvl;
if (lvl > 1) hasAnyUpgrade = true;
}
applyUnitStats(ut, false);
} else {
for (int b = 0; b < BRANCH_COUNT; b++) r.b();
}
}
}
});
}
private static void registerNetworkHandlers() {
Vars.netServer.addPacketHandler(PKT_REQ, (player, contents) -> {
if (player == null || player.team() == null || contents == null) return;
String[] parts = contents.split(":");
if (parts.length == 2) {
UnitType ut = Vars.content.unit(parts[0]);
int branch = Strings.parseInt(parts[1], -1);
if (ut != null && branch >= 0 && branch < BRANCH_COUNT) {
executeUpgradeOnAuthority(player.team(), ut, branch);
}
}
});
Vars.netClient.addPacketHandler(PKT_SYNC, contents -> {
deserializeAndApplyAll(contents);
if (onNetworkSyncCallback != null) {
onNetworkSyncCallback.run();
}
});
}
private static String serializeAll() {
StringBuilder sb = new StringBuilder();
sb.append(upgradedTeam.id);
for (int i = 0; i < managedUnits.size; i++) {
UnitType ut = managedUnits.get(i);
if (isUnitUpgraded(ut.id)) {
sb.append(';').append(ut.name);
for (int b = 0; b < BRANCH_COUNT; b++) {
sb.append(':').append(levelsByUnitId[ut.id][b]);
}
}
}
return sb.toString();
}
private static void deserializeAndApplyAll(String data) {
if (data == null || data.isEmpty()) return;
resetAll();
String[] parts = data.split(";");
upgradedTeam = Team.get(Strings.parseInt(parts[0], Team.sharded.id));
for (int i = 1; i < parts.length; i++) {
String[] vals = parts[i].split(":");
if (vals.length == BRANCH_COUNT + 1) {
UnitType ut = Vars.content.unit(vals[0]);
if (ut != null && ut.id < levelsByUnitId.length) {
for (int b = 0; b < BRANCH_COUNT; b++) {
int lvl = Mathf.clamp(Strings.parseInt(vals[b + 1], 1), 1, MAX_LEVELS[b]);
levelsByUnitId[ut.id][b] = lvl;
if (lvl > 1) hasAnyUpgrade = true;
}
applyUnitStats(ut, true);
}
}
}
}
private static BuildPlan findSecondPlan(Unit u, BuildPlan primary) {
if (u.plans == null || u.plans.size < 2) return null;
float maxRange = u.type.buildRange + 32f;
float maxRangeSq = maxRange * maxRange;
for (BuildPlan plan : u.plans) {
if (plan == primary || plan == null || plan.tile() == null) continue;
if (u.dst2(plan.drawx(), plan.drawy()) <= maxRangeSq) {
return plan;
}
}
return null;
}
private static boolean isUnitUpgraded(int id) {
for (int b = 0; b < BRANCH_COUNT; b++) {
if (levelsByUnitId[id][b] > 1) return true;
}
return false;
}
private static void resetAll() {
for (int i = 0; i < levelsByUnitId.length; i++) {
Arrays.fill(levelsByUnitId[i], 1);
}
Arrays.fill(damageMultByUnitId, 1f);
Arrays.fill(dualBuildByUnitId, false);
hasAnyUpgrade = false;
for (int i = 0; i < managedUnits.size; i++) {
applyUnitStats(managedUnits.get(i), false);
}
}
private static void buildManagedUnits() {
managedUnits.clear();
for (String name : CORE_UNIT_NAMES) {
UnitType ut = Vars.content.unit(name);
if (ut != null) {
managedUnits.add(ut);
int id = ut.id;
if (baseStatsById[id] == null) {
UnitBaseStats stats = new UnitBaseStats();
stats.health = ut.health;
stats.speed = ut.speed;
stats.buildSpeed = ut.buildSpeed;
baseStatsById[id] = stats;
}
}
}
}
public static int getLevel(UnitType unit, int branch) {
if (unit == null || unit.id >= levelsByUnitId.length || branch < 0 || branch >= BRANCH_COUNT) return 1;
return levelsByUnitId[unit.id][branch];
}
public static UnitBaseStats getBaseStats(UnitType unit) {
if (unit == null || unit.id >= baseStatsById.length) return null;
return baseStatsById[unit.id];
}
public static int getTierIndex(UnitType unit) {
int idx = managedUnits.indexOf(unit);
return Math.max(0, idx);
}
public static ItemStack[] getUpgradeCost(UnitType unit, int branch, int currentLevel) {
int tier = getTierIndex(unit) + 1;
int mult = currentLevel;
if (branch == 0) {
if (tier == 1) {
return ItemStack.with(itemSteel, 180, itemUpgradeChip, 8, Items.silicon, 150);
} else if (tier == 2) {
return ItemStack.with(itemCeramics, 220, itemTacticalChip, 10, Items.silicon, 250);
} else {
return ItemStack.with(itemCeramics, 350, itemCombatProcessor, 12, Items.silicon, 400);
}
}
if (tier == 1) {
return ItemStack.with(
itemSteel, 45 * mult,
itemBrass, 35 * mult,
Items.silicon, 40 * mult
);
} else if (tier == 2) {
return ItemStack.with(
itemSteel, 80 * mult,
itemUpgradeChip, 3 * mult,
Items.silicon, 75 * mult
);
} else {
return ItemStack.with(
itemCeramics, 100 * mult,
itemTacticalChip, 4 * mult,
Items.silicon, 120 * mult
);
}
}
public static boolean tryUpgrade(Team team, UnitType unit, int branch) {
if (unit == null || branch < 0 || branch >= BRANCH_COUNT) return false;
int curLvl = getLevel(unit, branch);
if (curLvl >= MAX_LEVELS[branch]) return false;
CoreBuild core = team.core();
if (core == null) return false;
ItemStack[] cost = getUpgradeCost(unit, branch, curLvl);
if (!Vars.state.rules.infiniteResources && !core.items.has(cost)) {
return false;
}
if (Vars.net.client()) {
Call.serverPacketReliable(PKT_REQ, unit.name + ":" + branch);
Sounds.uiButton.play();
return true;
}
return executeUpgradeOnAuthority(team, unit, branch);
}
private static boolean executeUpgradeOnAuthority(Team team, UnitType unit, int branch) {
if (unit == null || branch < 0 || branch >= BRANCH_COUNT) return false;
int curLvl = getLevel(unit, branch);
if (curLvl >= MAX_LEVELS[branch]) return false;
CoreBuild core = team.core();
if (core == null) return false;
ItemStack[] cost = getUpgradeCost(unit, branch, curLvl);
if (!Vars.state.rules.infiniteResources && !core.items.has(cost)) {
return false;
}
if (!Vars.state.rules.infiniteResources) {
core.items.remove(cost);
}
upgradedTeam = team;
levelsByUnitId[unit.id][branch] = curLvl + 1;
hasAnyUpgrade = true;
if (!Vars.headless) {
Sounds.uiButton.play();
}
applyUnitStats(unit, true);
if (Vars.net.server()) {
Call.clientPacketReliable(PKT_SYNC, serializeAll());
}
return true;
}
public static void applyUnitStats(UnitType unit, boolean showEffect) {
int id = unit.id;
UnitBaseStats base = baseStatsById[id];
if (base == null) return;
int lvlDual = levelsByUnitId[id][0];
int lvlHp = levelsByUnitId[id][1];
int lvlDmg = levelsByUnitId[id][2];
int lvlBuild = levelsByUnitId[id][3];
int lvlSpeed = levelsByUnitId[id][4];
dualBuildByUnitId[id] = lvlDual >= 2;
damageMultByUnitId[id] = 1f + BRANCH_BONUSES[2][lvlDmg - 1];
float newMaxHp = Math.round(base.health * (1f + BRANCH_BONUSES[1][lvlHp - 1]));
unit.health = newMaxHp;
unit.buildSpeed = base.buildSpeed * (1f + BRANCH_BONUSES[3][lvlBuild - 1]);
unit.speed = base.speed * (1f + BRANCH_BONUSES[4][lvlSpeed - 1]);
Groups.unit.each(u -> {
if (u.team == upgradedTeam && u.type == unit) {
float ratio = u.maxHealth > 0 ? Mathf.clamp(u.health / u.maxHealth, 0f, 1f) : 1f;
u.maxHealth = newMaxHp;
u.health = newMaxHp * ratio;
if (showEffect) {
Fx.upgradeCore.at(u.x, u.y, 0f, Pal.accent);
}
}
});
}
private static Item modItem(String name, Item fallback) {
Item found = Vars.content.item("new_era-" + name);
return found != null ? found : fallback;
}
}