package com.god353.newera;

import arc.Events;
import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.Time;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.Vars;
import mindustry.content.Fx;
import mindustry.content.Items;
import mindustry.game.EventType;
import mindustry.game.Team;
import mindustry.gen.Building;
import mindustry.gen.Call;
import mindustry.gen.Groups;
import mindustry.gen.Sounds;
import mindustry.graphics.Pal;
import mindustry.io.SaveFileReader;
import mindustry.io.SaveVersion;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Arrays;

public class TurretUpgradeManager {
    public static final int MAX_LEVEL = 10;
    private static final String PKT_REQ = "new-era-turret-req";
    private static final String PKT_SYNC = "new-era-turret-sync";

    public static final String[] LINE_NAMES = {
        "Кислотные",
        "Зенитные",
        "Огнемётные",
        "Напалмовые",
        "Рельсотроны",
        "Электро-арки",
        "Триумвират"
    };

    public static final String[][] LINE_TURRET_NAMES = {
        { "new_era-1a-toxic-fume", "new_era-1b-caustic-sprayer", "new_era-1c-contagion-emitter",
          "new_era-1d-corrosion-howitzer", "new_era-1e-acid-annihilator" },
        { "new_era-1f-flak-monel", "new_era-1g-flak-battery", "new_era-1h-heavy-flak",
          "new_era-1i-flak-annihilator" },
        { "new_era-1j-light-flamethrower", "new_era-1k-thermal-flamethrower", "new_era-1l-heavy-flamethrower",
          "new_era-1m-inferno-cannon", "new_era-1n-pyroclasm" },
        { "new_era-1o-stigma-nori", "new_era-1p-stigma-incendiary", "new_era-1q-stigma-pyre",
          "new_era-1r-stigma-cataclysm", "new_era-1s-stigma-infinity" },
        { "new_era-1t-radium-accelerator", "new_era-1u-omen-railgun",
          "new_era-1v-armageddon-railgun" },
        { "new_era-1y-discharge-cannon", "new_era-1z-storm-sovereign" },
        { "new_era-crimson-arbiter", "new_era-crimson-sovereign",
          "new_era-crimson-triumvirate" }
    };

    public static final float[][] LEVEL_BONUSES = {
        { 0.00f, 0.00f, 0.00f, 0.00f },
        { 0.15f, 0.00f, 0.00f, 0.20f },
        { 0.15f, 0.15f, 0.20f, 0.20f },
        { 0.30f, 0.15f, 0.20f, 0.40f },
        { 0.30f, 0.30f, 0.40f, 0.40f },
        { 0.50f, 0.30f, 0.40f, 0.65f },
        { 0.50f, 0.45f, 0.60f, 0.65f },
        { 0.75f, 0.45f, 0.60f, 0.90f },
        { 0.75f, 0.65f, 0.85f, 0.90f },
        { 1.00f, 0.80f, 1.00f, 1.25f }
    };

    public static final String[] LEVEL_DESCRIPTIONS = {
        "Базовая конфигурация",
        "+15% Урон, +20% Броня",
        "+15% Скорострельность, +20% Поворот башни",
        "+15% Урон, +20% Броня",
        "+15% Скорострельность, +20% Поворот башни",
        "+20% Урон, +25% Броня",
        "+15% Скорострельность, +20% Поворот башни",
        "+25% Урон, +25% Броня",
        "+20% Скорострельность, +25% Поворот башни",
        "+25% Урон, +15% Скорострельность, +15% Поворот, +35% Броня (Абсолют)"
    };

    private static int[] levelById = new int[0];
    private static float[] damageMultById = new float[0];
    private static TurretBaseStats[] statsById = new TurretBaseStats[0];

    private static boolean hasAnyUpgrade = false;
    private static Team upgradedTeam = Team.sharded;

    private static Item itemSteel, itemCeramics, itemTacticalChip, itemCombatProcessor;

    public static final Seq<Seq<Turret>> turretLines = new Seq<>(7);
    private static final Seq<Turret> allManagedTurrets = new Seq<>(32);

    // Колбэк для обновления открытого UI при приходе пакета по сети
    public static Runnable onNetworkSyncCallback;

    public static class TurretBaseStats {
        public float health;
        public float rotateSpeed;
        public float reload;
    }

    public static void init() {
        int totalBlocks = Vars.content.blocks().size;
        levelById = new int[totalBlocks];
        damageMultById = new float[totalBlocks];
        statsById = new TurretBaseStats[totalBlocks];

        Arrays.fill(levelById, 1);
        Arrays.fill(damageMultById, 1f);

        itemSteel = modItem("steel", Items.graphite);
        itemCeramics = modItem("aluminoceramics", Items.plastanium);
        itemTacticalChip = modItem("tactical-chip", Items.silicon);
        itemCombatProcessor = modItem("combat-processor", Items.surgeAlloy);

        buildTurretLines();
        registerNetworkHandlers();

        Events.on(EventType.WorldLoadEvent.class, e -> resetAllLevels());
        Events.on(EventType.ResetEvent.class, e -> resetAllLevels());

        // При подключении игрока в мультиплеере отправляем ему все текущие уровни
        Events.on(EventType.PlayerJoin.class, e -> {
            if (Vars.net.server() && hasAnyUpgrade && e.player != null && e.player.con != null) {
                Call.clientPacketReliable(e.player.con, PKT_SYNC, serializeAllLevels());
            }
        });

        Events.on(EventType.BlockBuildEndEvent.class, e -> {
            if (!hasAnyUpgrade || e.breaking || e.team != upgradedTeam) return;
            if (e.tile.build instanceof TurretBuild tb) {
                int id = tb.block.id;
                if (id < levelById.length && levelById[id] > 1) {
                    applyStatsToBuild(tb, id, levelById[id], false, true);
                }
            }
        });

        Events.run(EventType.Trigger.update, () -> {
            if (!hasAnyUpgrade) return;

            float dt = Time.delta;
            Groups.bullet.each(b -> {
                if (b.time <= dt && b.data == null && b.team == upgradedTeam && b.owner instanceof TurretBuild tb) {
                    b.data = Boolean.TRUE;
                    int id = tb.block.id;
                    if (id < damageMultById.length) {
                        float mult = damageMultById[id];
                        if (mult > 1.001f) {
                            b.damage *= mult;
                        }
                    }
                }
            });
        });

        SaveVersion.addCustomChunk("new-era-turret-upgrades-v2", new SaveFileReader.CustomChunk() {
            public boolean shouldWrite() {
                return hasAnyUpgrade;
            }

            @Override
            public void write(DataOutput stream) throws IOException {
                Writes w = new Writes(stream);
                w.b(upgradedTeam.id);

                int count = 0;
                for (int i = 0; i < allManagedTurrets.size; i++) {
                    if (levelById[allManagedTurrets.get(i).id] > 1) count++;
                }

                w.i(count);
                for (int i = 0; i < allManagedTurrets.size; i++) {
                    Turret t = allManagedTurrets.get(i);
                    int lvl = levelById[t.id];
                    if (lvl > 1) {
                        w.str(t.name);
                        w.b(lvl);
                    }
                }
            }

            @Override
            public void read(DataInput stream) throws IOException {
                resetAllLevels();
                Reads r = new Reads(stream);
                upgradedTeam = Team.get(r.ub());
                int count = r.i();
                for (int i = 0; i < count; i++) {
                    String name = r.str();
                    int lvl = Mathf.clamp(r.b(), 1, MAX_LEVEL);
                    Block b = Vars.content.block(name);
                    if (b instanceof Turret t && t.id < levelById.length && lvl > 1) {
                        setLevelInternal(t.id, lvl);
                    }
                }
                applyAllLevelsToWorld(false);
            }
        });
    }

    private static void registerNetworkHandlers() {
        // Сервер получает запрос на прокачку от клиента
        Vars.netServer.addPacketHandler(PKT_REQ, (player, contents) -> {
            if (player == null || player.team() == null) return;
            Block b = Vars.content.block(contents);
            if (b instanceof Turret t) {
                executeUpgradeOnAuthority(player.team(), t);
            }
        });

        // Клиент получает актуальные уровни от сервера
        Vars.netClient.addPacketHandler(PKT_SYNC, contents -> {
            deserializeAndApplyAll(contents);
            if (onNetworkSyncCallback != null) {
                onNetworkSyncCallback.run();
            }
        });
    }

    private static String serializeAllLevels() {
        StringBuilder sb = new StringBuilder();
        sb.append(upgradedTeam.id);
        for (int i = 0; i < allManagedTurrets.size; i++) {
            Turret t = allManagedTurrets.get(i);
            int lvl = levelById[t.id];
            if (lvl > 1) {
                sb.append(';').append(t.name).append(':').append(lvl);
            }
        }
        return sb.toString();
    }

    private static void deserializeAndApplyAll(String data) {
        if (data == null || data.isEmpty()) return;
        resetAllLevels();
        String[] parts = data.split(";");
        upgradedTeam = Team.get(Strings.parseInt(parts[0], Team.sharded.id));

        for (int i = 1; i < parts.length; i++) {
            String[] kv = parts[i].split(":");
            if (kv.length == 2) {
                Block b = Vars.content.block(kv[0]);
                int lvl = Mathf.clamp(Strings.parseInt(kv[1], 1), 1, MAX_LEVEL);
                if (b instanceof Turret t && t.id < levelById.length && lvl > 1) {
                    setLevelInternal(t.id, lvl);
                }
            }
        }
        applyAllLevelsToWorld(true);
    }

private static void resetAllLevels() {
Arrays.fill(levelById, 1);
Arrays.fill(damageMultById, 1f);
hasAnyUpgrade = false;
applyAllLevelsToWorld(false);
}
private static void setLevelInternal(int blockId, int lvl) {
levelById[blockId] = lvl;
damageMultById[blockId] = 1f + LEVEL_BONUSES[lvl - 1][0];
if (lvl > 1) {
hasAnyUpgrade = true;
}
}
private static void buildTurretLines() {
turretLines.clear();
allManagedTurrets.clear();
for (int c = 0; c < LINE_TURRET_NAMES.length; c++) {
String[] names = LINE_TURRET_NAMES[c];
Seq<Turret> line = new Seq<>(names.length);
for (int j = 0; j < names.length; j++) {
Block b = Vars.content.block(names[j]);
if (b instanceof Turret t) {
line.add(t);
int id = t.id;
if (statsById[id] == null) {
allManagedTurrets.add(t);
TurretBaseStats stats = new TurretBaseStats();
stats.health = t.health;
stats.rotateSpeed = t.rotateSpeed;
stats.reload = t.reload;
statsById[id] = stats;
}
}
}
turretLines.add(line);
}
}
public static int getLevel(String turretName) {
Block b = Vars.content.block(turretName);
if (b == null || b.id >= levelById.length) return 1;
return levelById[b.id];
}
public static int getLevel(Turret turret) {
int id = turret.id;
return (id >= 0 && id < levelById.length) ? levelById[id] : 1;
}
public static TurretBaseStats getBaseStats(Turret turret) {
int id = turret.id;
return (id >= 0 && id < statsById.length) ? statsById[id] : null;
}
public static int countBuiltTurrets(Team team, Turret turret) {
if (team == null || turret == null) return 0;
int count = 0;
for (Building b : Groups.build) {
if (b.team == team && b.block == turret) {
count++;
}
}
return count;
}
public static boolean isTurretAvailable(Turret turret) {
if (!Vars.state.isCampaign() || Vars.state.rules.infiniteResources) {
return true;
}
return turret.unlockedNow();
}
public static ItemStack[] getUpgradeCost(Turret turret, int currentLevel) {
int mult = currentLevel;
int tierFactor = Math.max(1, turret.size / 2);
if (currentLevel < 5) {
return ItemStack.with(
itemSteel, 40 * mult * tierFactor,
Items.silicon, 35 * mult * tierFactor,
itemTacticalChip, 2 * mult * tierFactor
);
} else {
int highMult = currentLevel - 4;
return ItemStack.with(
itemCeramics, 50 * highMult * tierFactor,
Items.silicon, 60 * highMult * tierFactor,
itemCombatProcessor, 2 * highMult * tierFactor
);
}
}
private static Item modItem(String name, Item fallback) {
Item found = Vars.content.item("new_era-" + name);
return found != null ? found : fallback;
}
public static boolean tryUpgrade(Team team, Turret turret) {
if (!isTurretAvailable(turret)) return false;
int cur = getLevel(turret);
if (cur >= MAX_LEVEL) return false;
CoreBuild core = team.core();
if (core == null) return false;
ItemStack[] cost = getUpgradeCost(turret, cur);
if (!Vars.state.rules.infiniteResources && !core.items.has(cost)) {
return false;
}
// Если мы клиент — отправляем запрос серверу и проигрываем звук клика
if (Vars.net.client()) {
Call.serverPacketReliable(PKT_REQ, turret.name);
Sounds.uiButton.play();
return true;
}
return executeUpgradeOnAuthority(team, turret);
}
private static boolean executeUpgradeOnAuthority(Team team, Turret turret) {
if (!isTurretAvailable(turret)) return false;
int id = turret.id;
int cur = getLevel(turret);
if (cur >= MAX_LEVEL) return false;
CoreBuild core = team.core();
if (core == null) return false;
ItemStack[] cost = getUpgradeCost(turret, cur);
if (!Vars.state.rules.infiniteResources && !core.items.has(cost)) {
return false;
}
if (!Vars.state.rules.infiniteResources) {
core.items.remove(cost);
}
upgradedTeam = team;
int nextLvl = cur + 1;
setLevelInternal(id, nextLvl);
if (!Vars.headless) {
Sounds.uiButton.play();
}
applyLevelToTurretType(turret, nextLvl, true);
// Если мы сервер — рассылаем обновление всем подключённым клиентам
if (Vars.net.server()) {
Call.clientPacketReliable(PKT_SYNC, serializeAllLevels());
}
return true;
}
public static void applyLevelToTurretType(Turret turret, int lvl, boolean showEffect) {
int id = turret.id;
TurretBaseStats base = statsById[id];
if (base == null) return;
int idx = Mathf.clamp(lvl - 1, 0, MAX_LEVEL - 1);
float[] bonus = LEVEL_BONUSES[idx];
turret.health = Math.round(base.health * (1f + bonus[3]));
turret.rotateSpeed = base.rotateSpeed * (1f + bonus[2]);
turret.reload = base.reload / (1f + bonus[1]);
for (Building b : Groups.build) {
if (b.team == upgradedTeam && b instanceof TurretBuild tb && tb.block == turret) {
applyStatsToBuild(tb, id, lvl, showEffect, false);
}
}
}
private static void applyStatsToBuild(TurretBuild tb, int id, int lvl, boolean showEffect, boolean justBuilt) {
TurretBaseStats base = statsById[id];
if (base == null) return;
float[] bonus = LEVEL_BONUSES[Mathf.clamp(lvl - 1, 0, MAX_LEVEL - 1)];
float newMaxHp = base.health * (1f + bonus[3]);
if (justBuilt) {
tb.maxHealth = newMaxHp;
tb.health = newMaxHp;
} else {
float ratio = tb.maxHealth > 0 ? Mathf.clamp(tb.health / tb.maxHealth, 0f, 1f) : 1f;
tb.maxHealth = newMaxHp;
tb.health = newMaxHp * ratio;
}
if (showEffect) {
Fx.upgradeCore.at(tb.x, tb.y, 0f, Pal.accent);
}
}
public static void applyAllLevelsToWorld(boolean showEffect) {
for (int i = 0, n = allManagedTurrets.size; i < n; i++) {
Turret t = allManagedTurrets.get(i);
applyLevelToTurretType(t, levelById[t.id], showEffect);
}
}
public static float getDamageMultiplier(Turret turret) {
int id = turret.id;
return (id >= 0 && id < damageMultById.length) ? damageMultById[id] : 1f;
}
}