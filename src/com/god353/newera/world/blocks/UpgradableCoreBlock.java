package com.god353.newera.world.blocks;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.TextureRegion;
import arc.math.Angles;
import arc.math.Mathf;
import arc.scene.ui.Label;
import arc.scene.ui.layout.Table;
import arc.util.Nullable;
import arc.util.Time;
import arc.util.io.Reads;
import arc.util.io.Writes;
import mindustry.Vars;
import mindustry.content.Fx;
import mindustry.content.Items;
import mindustry.entities.Units;
import mindustry.entities.bullet.BasicBulletType;
import mindustry.entities.bullet.BulletType;
import mindustry.gen.Icon;
import mindustry.gen.Sounds;
import mindustry.gen.Unit;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.type.Item;
import mindustry.type.ItemStack;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.blocks.storage.CoreBlock;

public class UpgradableCoreBlock extends CoreBlock {
    public int[] capacityBonuses = {0};
    public int[] unitCapBonuses = {0};
    public float[] regenPerSecond = {0f};
    public int[] turretCounts = {0};

    public float turretRange = 220f;
    public float turretReload = 20f;
    public float turretOffsetScale = 0.34f;
    public BulletType turretBullet;
    public TextureRegion turretRegion;
    public TextureRegion turretTeamRegion;

    private float[][] cornerOffsets = new float[0][0];
    private float turretRangeSq;
    private boolean hasTeamRegion;

    @Nullable
    private Item itemSteel, itemBrass, itemCeramics, itemCobaltChrome, itemChip, itemNiobium, itemTantalum;

    public UpgradableCoreBlock(String name) {
        super(name);
        configurable = true;
        // ВАЖНО: false, иначе Mindustry автоматически применяет последний апгрейд ко всем новым ядрам этого типа!
        saveConfig = false;
        clearOnDoubleTap = false;

        config(Integer.class, (UpgradableCoreBuild build, Integer branch) -> {
            build.tryUpgrade(branch);
        });
    }

    @Override
    public void init() {
        super.init();
        if (turretBullet == null) {
            turretBullet = new BasicBulletType(8.0f, 45f) {{
                width = 8f;
                height = 12f;
                lifetime = 28f;
                frontColor = Color.white;
                backColor = Pal.accent;
                hitEffect = Fx.hitBulletSmall;
            }};
        }

        float offset = (size * Vars.tilesize) * turretOffsetScale;
        cornerOffsets = new float[][]{
            {offset, offset},
            {-offset, -offset},
            {-offset, offset},
            {offset, -offset}
        };
        turretRangeSq = turretRange * turretRange;

        itemSteel = modItem("steel", Items.graphite);
        itemBrass = modItem("brass", Items.copper);
        itemCeramics = modItem("aluminoceramics", Items.plastanium);
        itemCobaltChrome = modItem("cobalt-chrome", Items.thorium);
        itemChip = modItem("upgrade-chip", Items.phaseFabric);
        itemNiobium = modItem("niobium", Items.surgeAlloy);
        itemTantalum = modItem("tantalum", Items.surgeAlloy);
    }

    @Override
    public void load() {
        super.load();
        turretRegion = Core.atlas.find(name + "-defense", Core.atlas.find(name + "-turret", Core.atlas.find("duo")));
        turretTeamRegion = Core.atlas.find(name + "-defense-team");
        hasTeamRegion = turretTeamRegion != null && turretTeamRegion.found();
    }

    private Item modItem(String name, Item fallback) {
        Item found = Vars.content.item("new_era-" + name);
        return found != null ? found : fallback;
    }

    public int getMaxLevel(int branch) {
        switch (branch) {
            case 1: return Math.max(1, capacityBonuses.length);
            case 2: return Math.max(1, unitCapBonuses.length);
            case 3: return Math.max(1, regenPerSecond.length);
            case 4: return Math.max(1, turretCounts.length);
            default: return 1;
        }
    }

    public ItemStack[] getUpgradeCost(int branch, int currentLevel) {
        int mult = currentLevel;
        boolean isCitadel = size <= 7;

        switch (branch) {
            case 1:
                return isCitadel
                    ? ItemStack.with(itemSteel, 400 * mult, itemBrass, 250 * mult, Items.silicon, 300 * mult)
                    : ItemStack.with(itemCeramics, 500 * mult, itemCobaltChrome, 350 * mult, Items.silicon, 600 * mult);
            case 2:
                return isCitadel
                    ? ItemStack.with(itemChip, 8 * mult, itemBrass, 300 * mult, Items.silicon, 350 * mult)
                    : ItemStack.with(itemChip, 15 * mult, itemNiobium, 250 * mult, Items.silicon, 500 * mult);
            case 3:
                return isCitadel
                    ? ItemStack.with(itemCeramics, 350 * mult, Items.titanium, 300 * mult, Items.silicon, 400 * mult)
                    : ItemStack.with(itemCeramics, 600 * mult, itemTantalum, 250 * mult, Items.silicon, 600 * mult);
            case 4:
                return ItemStack.with(itemCobaltChrome, 450 * mult, itemChip, 20 * mult, itemTantalum, 200 * mult);
            default:
                return ItemStack.empty;
        }
    }

    public static void showUpgradeDialogFor(CoreBuild core) {
        if (!(core instanceof UpgradableCoreBuild uCore)) return;
        BaseDialog dialog = new BaseDialog("Модернизация ядра: " + core.block.localizedName + " (" + core.tileX() + ", " + core.tileY() + ")");
        dialog.addCloseButton();
        dialog.cont.table(main -> {
            buildCoreUpgradeUI(main, uCore);
        }).width(580f);
        dialog.show();
    }

    public static void buildCoreUpgradeUI(Table main, UpgradableCoreBuild core) {
        if (core == null || !(core.block instanceof UpgradableCoreBlock block)) return;
        main.defaults().pad(6f).growX();

        if (block.getMaxLevel(1) > 1) {
            buildBranchRow(main, core, 1, "Вместимость склада", () -> core.capLevel,
                () -> "+" + core.cachedCapBonus + " ед.");
            main.row();
        }
        if (block.getMaxLevel(2) > 1) {
            buildBranchRow(main, core, 2, "Лимит юнитов", () -> core.unitLevel,
                () -> "+" + core.extraUnitCap() + " юнитов");
            main.row();
        }
        if (block.getMaxLevel(3) > 1) {
            buildBranchRow(main, core, 3, "Регенерация ядра", () -> core.regenLevel,
                () -> (int) core.cachedRegen + " HP/сек");
            main.row();
        }
        if (block.getMaxLevel(4) > 1) {
            int maxTurrets = block.turretCounts[block.turretCounts.length - 1];
            buildBranchRow(main, core, 4, "Защитные турели", () -> core.turretLevel,
                () -> core.cachedTurretCount + " / " + maxTurrets + " шт.");
        }
    }

    private static void buildBranchRow(Table parent, UpgradableCoreBuild core, int branch, String title, arc.func.Intp levelProv, arc.func.Prov<String> statProv) {
        UpgradableCoreBlock block = (UpgradableCoreBlock) core.block;
        int maxLvl = block.getMaxLevel(branch);

        parent.table(Styles.grayPanel, row -> {
            row.left().margin(10f);
            row.table(info -> {
                info.left();
                info.label(() -> title + " [accent](Ур. " + levelProv.get() + "/" + maxLvl + ")").left().row();
                info.label(() -> "[lightgray]Текущий бонус: [white]" + statProv.get()).left().row();
                info.table(costTable -> {
                    costTable.left();
                    final int[] lastDrawnLvl = {-1};
                    costTable.update(() -> {
                        int lvl = levelProv.get();
                        if (lvl != lastDrawnLvl[0]) {
                            lastDrawnLvl[0] = lvl;
                            costTable.clearChildren();
                            if (lvl >= maxLvl) {
                                costTable.add("[lime]Максимальный уровень").left();
                            } else {
                                ItemStack[] cost = block.getUpgradeCost(branch, lvl);
                                for (ItemStack stack : cost) {
                                    costTable.image(stack.item.uiIcon).size(18f).padRight(2f);
                                    Label lbl = costTable.add("").padRight(8f).get();
                                    lbl.update(() -> {
                                        boolean enough = Vars.state.rules.infiniteResources || core.items.has(stack.item, stack.amount);
                                        lbl.setText((enough ? "[white]" : "[scarlet]") + stack.amount);
                                    });
                                }
                            }
                        }
                    });
                }).left().padTop(4f);
            }).growX();

            row.button("Улучшить", Icon.up, () -> {
                core.configure(branch);
            }).size(155f, 44f).disabled(b -> {
                if (!core.isValid()) return true;
                int lvl = levelProv.get();
                if (lvl >= maxLvl) return true;
                if (Vars.state.rules.infiniteResources) return false;
                return !core.items.has(block.getUpgradeCost(branch, lvl));
            });
        }).growX();
    }

    public class UpgradableCoreBuild extends CoreBuild {
        public int capLevel = 1;
        public int unitLevel = 1;
        public int regenLevel = 1;
        public int turretLevel = 1;

        public int cachedCapBonus = 0;
        public float cachedRegen = 0f;
        public int cachedTurretCount = 0;

        public float regenTimer = 0f;
        public float retargetTimer = 0f;
        public float[] turretReloads = new float[4];
        public float[] turretRotations = {45f, 135f, 225f, 315f};
        private final Unit[] turretTargets = new Unit[4];

        private Unit bestTarget;
        private float bestDst2;
private float searchX, searchY;
@Override
public void created() {
super.created();
recalculateStats();
}
private void recalculateStats() {
cachedCapBonus = capacityBonuses.length > 0
? capacityBonuses[Mathf.clamp(capLevel - 1, 0, capacityBonuses.length - 1)]
: 0;
cachedRegen = regenPerSecond.length > 0
? regenPerSecond[Mathf.clamp(regenLevel - 1, 0, regenPerSecond.length - 1)]
: 0f;
int rawTurrets = turretCounts.length > 0
? turretCounts[Mathf.clamp(turretLevel - 1, 0, turretCounts.length - 1)]
: 0;
cachedTurretCount = Math.min(rawTurrets, 4);
}
@Override
public void onProximityUpdate() {
super.onProximityUpdate();
storageCapacity += cachedCapBonus;
}
public int extraUnitCap() {
if (unitCapBonuses.length == 0) return 0;
return unitCapBonuses[Mathf.clamp(unitLevel - 1, 0, unitCapBonuses.length - 1)];
}
private Unit findNearestEnemy(float tx, float ty) {
bestTarget = null;
bestDst2 = turretRangeSq;
searchX = tx;
searchY = ty;
Units.nearbyEnemies(team, tx - turretRange, ty - turretRange, turretRange * 2f, turretRange * 2f, u -> {
if (u.isValid() && !u.dead) {
float d2 = u.dst2(searchX, searchY);
if (d2 < bestDst2) {
bestDst2 = d2;
bestTarget = u;
}
}
});
return bestTarget;
}
@Override
public void updateTile() {
super.updateTile();
if (cachedRegen > 0f && health < maxHealth) {
heal(cachedRegen * Time.delta / 60f);
regenTimer += Time.delta;
if (regenTimer >= 45f) {
regenTimer = 0f;
Fx.healBlockFull.at(x, y, block.size, Pal.heal);
}
}
if (cachedTurretCount > 0) {
retargetTimer += Time.delta;
boolean needRetarget = retargetTimer >= 10f;
if (needRetarget) retargetTimer = 0f;
float dt = Time.delta;
for (int i = 0; i < cachedTurretCount; i++) {
float tx = x + cornerOffsets[i][0];
float ty = y + cornerOffsets[i][1];
turretReloads[i] += dt;
Unit target = turretTargets[i];
if (target == null || target.dead || !target.isValid() || target.team == team || target.dst2(tx, ty) > turretRangeSq) {
target = findNearestEnemy(tx, ty);
turretTargets[i] = target;
} else if (needRetarget) {
target = findNearestEnemy(tx, ty);
turretTargets[i] = target;
}
if (target != null) {
float targetAngle = Angles.angle(tx, ty, target.x, target.y);
turretRotations[i] = Angles.moveToward(turretRotations[i], targetAngle, 5f * dt);
if (turretReloads[i] >= turretReload && Angles.within(turretRotations[i], targetAngle, 12f)) {
turretReloads[i] = 0f;
float bx = tx + Angles.trnsx(turretRotations[i], 6f);
float by = ty + Angles.trnsy(turretRotations[i], 6f);
turretBullet.create(this, team, bx, by, turretRotations[i]);
Sounds.shootDuo.at(bx, by, Mathf.random(0.9f, 1.1f));
}
}
}
}
}
@Override
public void draw() {
super.draw();
if (cachedTurretCount > 0 && turretRegion != null) {
Draw.z(Layer.turret);
for (int i = 0; i < cachedTurretCount; i++) {
float tx = x + cornerOffsets[i][0];
float ty = y + cornerOffsets[i][1];
float rot = turretRotations[i] - 90f;
Draw.rect(turretRegion, tx, ty, rot);
if (hasTeamRegion) {
Draw.color(team.color);
Draw.rect(turretTeamRegion, tx, ty, rot);
Draw.color();
}
}
Draw.z();
}
}
public float lastTapTime = 0f;
@Override
public void tapped() {
if (Time.time - lastTapTime < 25f) {
super.tapped();
} else {
lastTapTime = Time.time;
showUpgradeDialogFor(this);
}
}
@Override
public void buildConfiguration(Table table) {
table.button(Icon.upOpen, () -> {
showUpgradeDialogFor(this);
deselect();
}).size(48f).tooltip("Меню улучшений ядра");
}
public void tryUpgrade(int branch) {
int curLvl = getLevel(branch);
if (curLvl >= getMaxLevel(branch)) return;
ItemStack[] cost = getUpgradeCost(branch, curLvl);
if (!Vars.state.rules.infiniteResources && !items.has(cost)) return;
if (!Vars.state.rules.infiniteResources) {
items.remove(cost);
}
setLevel(branch, curLvl + 1);
Fx.upgradeCore.at(x, y, 0f, Pal.accent);
Sounds.uiButton.play();
}
private int getLevel(int branch) {
switch (branch) {
case 1: return capLevel;
case 2: return unitLevel;
case 3: return regenLevel;
case 4: return turretLevel;
default: return 1;
}
}
private void setLevel(int branch, int val) {
switch (branch) {
case 1:
capLevel = val;
recalculateStats();
onProximityUpdate();
break;
case 2:
unitLevel = val;
if (unitCapBonuses.length > 0) {
int prev = unitCapBonuses[Mathf.clamp(val - 2, 0, unitCapBonuses.length - 1)];
int next = unitCapBonuses[Mathf.clamp(val - 1, 0, unitCapBonuses.length - 1)];
team.data().unitCap += (next - prev);
}
break;
case 3:
regenLevel = val;
recalculateStats();
break;
case 4:
turretLevel = val;
recalculateStats();
break;
}
}
@Override
public void onRemoved() {
if (unitLevel > 1) {
team.data().unitCap -= extraUnitCap();
}
super.onRemoved();
}
@Override
public void write(Writes write) {
super.write(write);
write.b(capLevel);
write.b(unitLevel);
write.b(regenLevel);
write.b(turretLevel);
}
@Override
public void read(Reads read, byte revision) {
super.read(read, revision);
capLevel = read.b();
unitLevel = read.b();
regenLevel = read.b();
turretLevel = read.b();
recalculateStats();
if (unitLevel > 1) {
team.data().unitCap += extraUnitCap();
}
onProximityUpdate();
}
}
}