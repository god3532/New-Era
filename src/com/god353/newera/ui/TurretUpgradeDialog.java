package com.god353.newera.ui;

import arc.Core;
import arc.Events;
import arc.input.KeyBind;
import arc.input.KeyCode;
import arc.math.Mathf;
import arc.scene.ui.ImageButton;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;
import arc.util.Strings;
import arc.util.Tmp;
import com.god353.newera.CoreUnitUpgradeManager;
import com.god353.newera.CoreUnitUpgradeManager.UnitBaseStats;
import com.god353.newera.TurretUpgradeManager;
import com.god353.newera.TurretUpgradeManager.TurretBaseStats;
import com.god353.newera.world.blocks.UpgradableCoreBlock;
import com.god353.newera.world.blocks.UpgradableCoreBlock.UpgradableCoreBuild;
import mindustry.Vars;
import mindustry.game.EventType;
import mindustry.gen.Icon;
import mindustry.gen.Tex;
import mindustry.type.ItemStack;
import mindustry.type.UnitType;
import mindustry.ui.Styles;
import mindustry.ui.dialogs.BaseDialog;
import mindustry.world.blocks.defense.turrets.Turret;
import mindustry.world.blocks.storage.CoreBlock.CoreBuild;

public class TurretUpgradeDialog extends BaseDialog {
    private static TurretUpgradeDialog instance;
    public static KeyBind openUpgradeKey;

    // 0 = Ядра, 1 = Турели, 2 = Юниты ядер
    private int mainCategory = 0;
    private int selectedLine = 0;
    private int selectedUnitIdx = 0;
    private UpgradableCoreBuild selectedCore = null;
    private Table rightPanel;

    // Фильтры списка турелей
    private boolean filterBuiltOnly = false;
    private boolean filterUpgradableOnly = false;

    public TurretUpgradeDialog() {
        super("Арсенал: Модернизация систем");
        addCloseButton();

        cont.table(root -> {
            // Левая боковая панель выбора раздела: "Ядра" / "Турели" / "Юниты ядер"
            root.table(Styles.grayPanel, sidebar -> {
                sidebar.top().margin(8f);

                sidebar.button("Ядра", Icon.home, Styles.togglet, () -> {
                    mainCategory = 0;
                    rebuildRightPanel();
                }).checked(b -> mainCategory == 0).size(170f, 56f).padBottom(8f).row();

                sidebar.button("Турели", Icon.turret, Styles.togglet, () -> {
                    mainCategory = 1;
                    rebuildRightPanel();
                }).checked(b -> mainCategory == 1).size(170f, 56f).padBottom(8f).row();

                sidebar.button("Юниты ядер", Icon.units, Styles.togglet, () -> {
                    mainCategory = 2;
                    rebuildRightPanel();
                }).checked(b -> mainCategory == 2).size(170f, 56f);
            }).width(190f).growY().padRight(10f);

            // Правая основная рабочая область
            rightPanel = new Table();
            root.add(rightPanel).grow();
        }).width(1140f).height(620f);

        shown(this::rebuildRightPanel);
    }

    private void rebuildRightPanel() {
        rightPanel.clearChildren();
        rightPanel.top();

        if (mainCategory == 0) {
            buildCoresSection();
        } else if (mainCategory == 1) {
            buildTurretsSection();
        } else {
            buildCoreUnitsSection();
        }
    }

    private void buildCoresSection() {
        Seq<UpgradableCoreBuild> upgradableCores = new Seq<>();
        if (Vars.player != null && Vars.player.team() != null) {
            for (CoreBuild core : Vars.player.team().cores()) {
                if (core instanceof UpgradableCoreBuild uCore) {
                    upgradableCores.add(uCore);
                }
            }
        }

        if (upgradableCores.isEmpty()) {
            rightPanel.add("[lightgray]У вас нет улучшаемых ядер в этом секторе.\nПостройте ядро [accent]Цитадель[lightgray] или более высокого уровня.").center().padTop(80f);
            return;
        }

        if (selectedCore == null || !upgradableCores.contains(selectedCore)) {
            selectedCore = upgradableCores.first();
        }

        if (upgradableCores.size > 1) {
            rightPanel.table(Styles.grayPanel, selectorBox -> {
                selectorBox.left().margin(8f);
                selectorBox.add("[accent]Выберите ядро для модернизации (" + upgradableCores.size + " шт.):").left().padBottom(6f).row();

                Table grid = new Table();
                grid.left();
                int col = 0;
                for (UpgradableCoreBuild core : upgradableCores) {
                    String label = core.block.localizedName + "\n[lightgray](" + core.tileX() + ", " + core.tileY() + ")";
                    grid.button(b -> {
                        b.image(core.block.uiIcon).size(26f).padRight(6f);
                        b.add(label).left();
                    }, Styles.togglet, () -> {
                        selectedCore = core;
                        rebuildRightPanel();
                    }).checked(b -> selectedCore == core).size(215f, 50f).pad(3f);

                    col++;
                    if (col >= 4) {
                        col = 0;
                        grid.row();
                    }
                }

                ScrollPane gridPane = new ScrollPane(grid);
                gridPane.setFadeScrollBars(false);
                float maxGridHeight = upgradableCores.size > 4 ? 135f : 62f;
                selectorBox.add(gridPane).growX().height(maxGridHeight);
            }).growX().padBottom(10f).row();
        }

        final UpgradableCoreBuild targetCore = selectedCore;
        rightPanel.table(header -> {
            header.left();
            header.image(targetCore.block.uiIcon).size(36f).padRight(8f);
            header.add("[accent]" + targetCore.block.localizedName + " [lightgray](координаты: " + targetCore.tileX() + ", " + targetCore.tileY() + ")").left().growX();
            header.button("На карте", Icon.eye, () -> {
                hide();
                if (targetCore.isValid() && Vars.control != null && Vars.control.input != null) {
                    Vars.control.input.panCamera(Tmp.v1.set(targetCore.x, targetCore.y));
                }
            }).size(150f, 42f);
        }).growX().padBottom(8f).row();

        Table branchesTable = new Table();
        branchesTable.top();
        UpgradableCoreBlock.buildCoreUpgradeUI(branchesTable, targetCore);

        ScrollPane branchesPane = new ScrollPane(branchesTable);
        branchesPane.setFadeScrollBars(false);
        rightPanel.add(branchesPane).grow();
    }

    private void buildCoreUnitsSection() {
        Seq<UnitType> units = CoreUnitUpgradeManager.managedUnits;
        if (units.isEmpty()) {
            rightPanel.add("[lightgray]Юниты ядер не найдены.").center().padTop(80f);
            return;
        }

        selectedUnitIdx = Mathf.clamp(selectedUnitIdx, 0, units.size - 1);

        // Верхняя панель выбора юнита ядра (Искра / Валькирия / Эра-Прайм)
        rightPanel.table(unitTabs -> {
            for (int i = 0; i < units.size; i++) {
                final int idx = i;
                UnitType ut = units.get(i);
                unitTabs.button(b -> {
                    b.image(ut.uiIcon).size(32f).padRight(8f);
                    b.add(ut.localizedName).left();
                }, Styles.togglet, () -> {
                    selectedUnitIdx = idx;
                    rebuildRightPanel();
                }).checked(b -> selectedUnitIdx == idx).height(52f).growX().pad(3f);
            }
        }).growX().padBottom(10f).row();

        final UnitType unit = units.get(selectedUnitIdx);
        UnitBaseStats base = CoreUnitUpgradeManager.getBaseStats(unit);

        // Сводная карточка выбранного юнита с его текущими характеристиками
        rightPanel.table(Styles.grayPanel, summary -> {
            summary.left().margin(10f);
            summary.image(unit.uiIcon).size(56f).padRight(14f);
            summary.table(stats -> {
                stats.left();
                stats.add("[accent]" + unit.localizedName).left().padBottom(4f).row();
                if (base != null) {
                    int lvlDual = CoreUnitUpgradeManager.getLevel(unit, 0);
                    int lvlHp = CoreUnitUpgradeManager.getLevel(unit, 1);
                    int lvlDmg = CoreUnitUpgradeManager.getLevel(unit, 2);
                    int lvlBuild = CoreUnitUpgradeManager.getLevel(unit, 3);
                    int lvlSpeed = CoreUnitUpgradeManager.getLevel(unit, 4);

                    int curHp = Math.round(base.health * (1f + CoreUnitUpgradeManager.BRANCH_BONUSES[1][lvlHp - 1]));
                    int dmgPct = Math.round((1f + CoreUnitUpgradeManager.BRANCH_BONUSES[2][lvlDmg - 1]) * 100f);
                    float curBuild = base.buildSpeed * (1f + CoreUnitUpgradeManager.BRANCH_BONUSES[3][lvlBuild - 1]);
                    float curSpeed = base.speed * (1f + CoreUnitUpgradeManager.BRANCH_BONUSES[4][lvlSpeed - 1]);
                    int beams = lvlDual >= 2 ? 2 : 1;

                    stats.add(
                        "[lightgray]HP: [white]" + curHp +
                        "   [lightgray]Урон: [white]" + dmgPct + "%" +
                        "   [lightgray]Строительство: [white]" + Strings.autoFixed(curBuild, 2) + "x" +
                        "   [lightgray]Скорость: [white]" + Strings.autoFixed(curSpeed, 2) +
                        "   [lightgray]Лучи стройки: [accent]" + beams + " шт."
                    ).left();
                }
            }).growX();
        }).growX().padBottom(8f).row();

        // Список из 5 веток улучшений юнита
        Table listTable = new Table();
        listTable.top();

        for (int b = 0; b < CoreUnitUpgradeManager.BRANCH_COUNT; b++) {
            final int branch = b;
			int curLvl = CoreUnitUpgradeManager.getLevel(unit, branch);
int maxLvl = CoreUnitUpgradeManager.MAX_LEVELS[branch];
boolean isMax = curLvl >= maxLvl;
listTable.table(Styles.grayPanel, row -> {
row.left().margin(10f);
row.table(info -> {
info.left();
info.add(CoreUnitUpgradeManager.BRANCH_NAMES[branch] + " [accent](Ур. " + curLvl + "/" + maxLvl + ")").left().padBottom(3f).row();
String bonusText = formatUnitBranchPreview(unit, base, branch, curLvl, maxLvl);
info.add(bonusText).left().padBottom(4f).row();
// Стоимость следующего уровня
info.table(costBox -> {
costBox.left();
costBox.update(() -> {
costBox.clearChildren();
int lvlNow = CoreUnitUpgradeManager.getLevel(unit, branch);
if (lvlNow >= maxLvl) {
costBox.add("[lime]Максимальный уровень").left();
} else if (Vars.player != null && Vars.player.team() != null && Vars.player.team().core() != null) {
costBox.add("[lightgray]Стоимость: ").left();
ItemStack[] cost = CoreUnitUpgradeManager.getUpgradeCost(unit, branch, lvlNow);
for (ItemStack s : cost) {
costBox.image(s.item.uiIcon).size(18f).padRight(2f);
boolean ok = Vars.state.rules.infiniteResources || Vars.player.team().core().items.has(s.item, s.amount);
costBox.add((ok ? "[white]" : "[scarlet]") + s.amount).padRight(8f);
}
}
});
}).left();
}).growX().padRight(10f);
row.button("Улучшить", Icon.up, () -> {
if (Vars.player != null && CoreUnitUpgradeManager.tryUpgrade(Vars.player.team(), unit, branch)) {
rebuildRightPanel();
}
}).size(155f, 46f).disabled(btn -> {
int lvlNow = CoreUnitUpgradeManager.getLevel(unit, branch);
if (lvlNow >= maxLvl) return true;
if (Vars.state.rules.infiniteResources) return false;
if (Vars.player == null || Vars.player.team() == null || Vars.player.team().core() == null) return true;
return !Vars.player.team().core().items.has(CoreUnitUpgradeManager.getUpgradeCost(unit, branch, lvlNow));
});
}).growX().padBottom(6f).row();
}
ScrollPane pane = new ScrollPane(listTable);
pane.setFadeScrollBars(false);
rightPanel.add(pane).grow();
}
private String formatUnitBranchPreview(UnitType unit, UnitBaseStats base, int branch, int curLvl, int maxLvl) {
boolean isMax = curLvl >= maxLvl;
float curVal = CoreUnitUpgradeManager.BRANCH_BONUSES[branch][curLvl - 1];
float nextVal = isMax ? curVal : CoreUnitUpgradeManager.BRANCH_BONUSES[branch][curLvl];
switch (branch) {
case 0: // Параллельное строительство
if (isMax) {
return "[lime]Активно: [white]Одновременное строительство [accent]2 блоков[white] двумя лучами.";
}
return "[lightgray]Эффект: [white]1 блок -> [lime]2 блока одновременно[lightgray] (добавляет второй строительный луч)";
case 1: // HP
if (base == null) return "";
int curHp = Math.round(base.health * (1f + curVal));
int nextHp = Math.round(base.health * (1f + nextVal));
return isMax
? "[lime]Бонус: [white]" + curHp + " HP (+" + Math.round(curVal * 100f) + "%)"
: "[lightgray]Прочность: [white]" + curHp + " HP -> [lime]" + nextHp + " HP[lightgray] (+" + Math.round(nextVal * 100f) + "%)";
case 2: // Урон
int curDmg = Math.round((1f + curVal) * 100f);
int nextDmg = Math.round((1f + nextVal) * 100f);
return isMax
? "[lime]Бонус: [white]" + curDmg + "% урона"
: "[lightgray]Множитель урона: [white]" + curDmg + "% -> [lime]" + nextDmg + "%";
case 3: // Скорость строительства
if (base == null) return "";
float curBld = base.buildSpeed * (1f + curVal);
float nextBld = base.buildSpeed * (1f + nextVal);
return isMax
? "[lime]Бонус: [white]" + Strings.autoFixed(curBld, 2) + "x (+" + Math.round(curVal * 100f) + "%)"
: "[lightgray]Скорость стройки: [white]" + Strings.autoFixed(curBld, 2) + "x -> [lime]" + Strings.autoFixed(nextBld, 2) + "x";
case 4: // Скорость полёта
if (base == null) return "";
float curSpd = base.speed * (1f + curVal);
float nextSpd = base.speed * (1f + nextVal);
return isMax
? "[lime]Бонус: [white]" + Strings.autoFixed(curSpd, 2) + " (+" + Math.round(curVal * 100f) + "%)"
: "[lightgray]Скорость полёта: [white]" + Strings.autoFixed(curSpd, 2) + " -> [lime]" + Strings.autoFixed(nextSpd, 2);
default:
return "";
}
}
private void buildTurretsSection() {
rightPanel.table(tabs -> {
for (int i = 0; i < TurretUpgradeManager.LINE_NAMES.length; i++) {
final int lineIdx = i;
tabs.button(b -> {
b.add(TurretUpgradeManager.LINE_NAMES[lineIdx]).fontScale(0.86f).padLeft(4f).padRight(4f);
}, Styles.togglet, () -> {
selectedLine = lineIdx;
rebuildRightPanel();
}).checked(b -> selectedLine == lineIdx).height(44f).growX().pad(1.5f);
}
}).growX().padBottom(6f).row();
rightPanel.table(Styles.grayPanel, filterBar -> {
filterBar.left().margin(6f);
filterBar.add("[lightgray]Фильтры: ").padRight(10f);
filterBar.check("Только построенные", filterBuiltOnly, val -> {
filterBuiltOnly = val;
rebuildRightPanel();
}).padRight(18f);
filterBar.check("Доступные для апгрейда", filterUpgradableOnly, val -> {
filterUpgradableOnly = val;
rebuildRightPanel();
});
}).growX().padBottom(8f).row();
Table listTable = new Table();
listTable.top();
if (selectedLine >= 0 && selectedLine < TurretUpgradeManager.turretLines.size) {
Seq<Turret> line = TurretUpgradeManager.turretLines.get(selectedLine);
int shownCount = 0;
for (Turret turret : line) {
int builtCount = Vars.player != null ? TurretUpgradeManager.countBuiltTurrets(Vars.player.team(), turret) : 0;
boolean available = TurretUpgradeManager.isTurretAvailable(turret);
int lvl = TurretUpgradeManager.getLevel(turret);
if (filterBuiltOnly && builtCount == 0) continue;
if (filterUpgradableOnly) {
if (!available || lvl >= TurretUpgradeManager.MAX_LEVEL) continue;
if (!Vars.state.rules.infiniteResources) {
CoreBuild core = Vars.player != null && Vars.player.team() != null ? Vars.player.team().core() : null;
if (core == null || !core.items.has(TurretUpgradeManager.getUpgradeCost(turret, lvl))) continue;
}
}
shownCount++;
buildTurretCard(listTable, turret, builtCount);
}
if (shownCount == 0) {
String msg = (filterBuiltOnly || filterUpgradableOnly)
? "[lightgray]Нет турелей в этой линейке, подходящих под выбранные фильтры."
: "[lightgray]Турели этой линейки не найдены.";
listTable.add(msg).padTop(40f);
}
}
ScrollPane pane = new ScrollPane(listTable);
pane.setFadeScrollBars(false);
rightPanel.add(pane).grow();
}
private void buildTurretCard(Table listTable, Turret turret, int builtCount) {
listTable.table(Styles.grayPanel, card -> {
card.left().margin(10f);
card.table(left -> {
left.image(turret.uiIcon).size(56f).padBottom(4f).row();
left.add(turret.localizedName).wrap().width(145f).center().row();
String builtStr = builtCount > 0 ? " [accent](" + builtCount + " шт.)" : " [darkgray](0 шт.)";
left.add("[lightgray]" + turret.size + "x" + turret.size + builtStr).center();
}).width(155f).padRight(12f);
card.table(info -> {
info.left();
boolean available = TurretUpgradeManager.isTurretAvailable(turret);
if (!available) {
info.add("[scarlet]Не исследовано в древе технологий").left().padBottom(4f).row();
info.add("[lightgray]Изучите эту турель, чтобы открыть доступ к модернизации.").left();
return;
}
int lvl = TurretUpgradeManager.getLevel(turret.name);
boolean isMax = lvl >= TurretUpgradeManager.MAX_LEVEL;
info.add("Уровень модернизации: [accent]" + lvl + " / " + TurretUpgradeManager.MAX_LEVEL).left().padBottom(4f).row();
TurretBaseStats base = TurretUpgradeManager.getBaseStats(turret);
if (base != null) {
float[] curBonus = TurretUpgradeManager.LEVEL_BONUSES[Mathf.clamp(lvl - 1, 0, TurretUpgradeManager.MAX_LEVEL - 1)];
float[] nextBonus = isMax ? curBonus : TurretUpgradeManager.LEVEL_BONUSES[lvl];
int curHp = Math.round(base.health * (1f + curBonus[3]));
int nextHp = Math.round(base.health * (1f + nextBonus[3]));
float curFireRate = (60f / base.reload) * (1f + curBonus[1]);
float nextFireRate = (60f / base.reload) * (1f + nextBonus[1]);
int curDmgPct = Math.round((1f + curBonus[0]) * 100f);
int nextDmgPct = Math.round((1f + nextBonus[0]) * 100f);
float curRot = base.rotateSpeed * (1f + curBonus[2]);
float nextRot = base.rotateSpeed * (1f + nextBonus[2]);
String statsPreview;
if (isMax) {
statsPreview = String.format(
"[lime]Итог: [lightgray]HP: [white]%d  [lightgray]Урон: [white]%d%%  [lightgray]Скоростр.: [white]%s/с  [lightgray]Поворот: [white]%s",
curHp, curDmgPct, Strings.autoFixed(curFireRate, 2), Strings.autoFixed(curRot, 1)
);
} else {
String hpPart = (nextHp > curHp) ? curHp + " -> [lime]" + nextHp : String.valueOf(curHp);
String dmgPart = (nextDmgPct > curDmgPct) ? curDmgPct + "% -> [lime]" + nextDmgPct + "%" : curDmgPct + "%";
String firePart = (nextFireRate > curFireRate + 0.001f)
? Strings.autoFixed(curFireRate, 2) + "/с -> [lime]" + Strings.autoFixed(nextFireRate, 2) + "/с"
: Strings.autoFixed(curFireRate, 2) + "/с";
String rotPart = (nextRot > curRot + 0.01f)
? Strings.autoFixed(curRot, 1) + " -> [lime]" + Strings.autoFixed(nextRot, 1)
: Strings.autoFixed(curRot, 1);
statsPreview = "[lightgray]HP: [white]" + hpPart +
"  [lightgray]Урон: [white]" + dmgPart +
"  [lightgray]Скоростр.: [white]" + firePart +
"  [lightgray]Поворот: [white]" + rotPart;
}
info.add(statsPreview).wrap().width(500f).left().padBottom(6f).row();
}
info.table(costBox -> {
costBox.left();
costBox.update(() -> {
costBox.clearChildren();
int curLvl = TurretUpgradeManager.getLevel(turret.name);
if (curLvl >= TurretUpgradeManager.MAX_LEVEL) {
costBox.add("[lime]Максимальный уровень достигнут!").left();
} else if (Vars.player.team().core() != null) {
costBox.add("[lightgray]Стоимость: ").left();
ItemStack[] cost = TurretUpgradeManager.getUpgradeCost(turret, curLvl);
for (ItemStack s : cost) {
costBox.image(s.item.uiIcon).size(18f).padRight(2f);
boolean ok = Vars.state.rules.infiniteResources || Vars.player.team().core().items.has(s.item, s.amount);
costBox.add((ok ? "[white]" : "[scarlet]") + s.amount).padRight(8f);
}
}
});
}).left();
}).growX().padRight(10f);
boolean available = TurretUpgradeManager.isTurretAvailable(turret);
card.button(available ? "Улучшить" : "Закрыто", available ? Icon.up : Icon.lock, () -> {
if (TurretUpgradeManager.tryUpgrade(Vars.player.team(), turret)) {
rebuildRightPanel();
}
}).size(155f, 48f).disabled(btn -> {
if (!TurretUpgradeManager.isTurretAvailable(turret)) return true;
int curLvl = TurretUpgradeManager.getLevel(turret.name);
if (curLvl >= TurretUpgradeManager.MAX_LEVEL) return true;
if (Vars.state.rules.infiniteResources) return false;
if (Vars.player.team().core() == null) return true;
return !Vars.player.team().core().items.has(TurretUpgradeManager.getUpgradeCost(turret, curLvl));
});
}).growX().padBottom(8f).row();
}
public static void initHUD() {
openUpgradeKey = KeyBind.add("new-era-open-upgrades", KeyCode.u, "new-era");
Events.on(EventType.ClientLoadEvent.class, e -> {
            instance = new TurretUpgradeDialog();
            TurretUpgradeManager.onNetworkSyncCallback = () -> {
                if (instance != null && instance.isShown()) instance.rebuildRightPanel();
            };
            CoreUnitUpgradeManager.onNetworkSyncCallback = () -> {
                if (instance != null && instance.isShown()) instance.rebuildRightPanel();
            };
Vars.ui.hudGroup.fill(t -> {
t.name = "new-era-turret-upgrade-hud";
t.bottom().right().marginBottom(295f).marginRight(4f);
t.visible(() -> Vars.ui.hudfrag.shown && !Vars.state.isMenu());
ImageButton btn = t.button(Icon.turret, Styles.cleari, () -> {
instance.show();
}).size(46f).tooltip("Модернизация систем").get();
btn.setBackground(Tex.buttonEdge3);
});
});
Events.run(EventType.Trigger.update, () -> {
if (instance == null || openUpgradeKey == null) return;
if (!Vars.state.isGame() || Vars.ui.chatfrag.shown() || Core.scene.hasField()) return;
if (Core.input.keyTap(openUpgradeKey)) {
if (instance.isShown()) {
instance.hide();
} else {
instance.show();
}
}
});
}
}