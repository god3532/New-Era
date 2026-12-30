package com.god353.newera;

import arc.util.Log;
import com.god353.newera.content.NEItems;
import com.god353.newera.planets.NEPlanets;
import com.god353.newera.ui.TurretUpgradeDialog;
import mindustry.Vars;
import mindustry.content.Blocks;
import mindustry.mod.Mod;
import mindustry.world.blocks.environment.Floor;

public class NewEraMod extends Mod {

    @Override
    public void loadContent() {
        Log.info("Loading New Era mod...");
        NEItems.load();
        ((Floor) Blocks.snow).itemDrop = NEItems.snow;
        ((Floor) Blocks.iceSnow).itemDrop = NEItems.snow;
        Log.info("Snow is now mineable from snow and iceSnow floors.");
        NEPlanets.load();
        Log.info("New Era mod loaded!");
    }

    @Override
    public void init() {
        super.init();
        NEPlanets.linkTechTree();
        TurretUpgradeManager.init();
		CoreUnitUpgradeManager.init();
        if (!Vars.headless) {
            TurretUpgradeDialog.initHUD();
        }
    }
}
