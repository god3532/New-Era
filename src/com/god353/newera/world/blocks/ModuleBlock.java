package com.god353.newera.world.blocks;

import arc.Core;
import arc.graphics.Color;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.graphics.g2d.TextureRegion;
import arc.math.Mathf;
import arc.struct.Seq;
import arc.util.Eachable;
import arc.util.Time;
import mindustry.entities.units.BuildPlan;
import mindustry.gen.Building;
import mindustry.graphics.Layer;
import mindustry.graphics.Pal;
import mindustry.ui.Bar;
import mindustry.world.Block;
import mindustry.world.blocks.defense.turrets.Turret.TurretBuild;
import mindustry.world.blocks.production.Drill.DrillBuild;
import mindustry.world.blocks.production.GenericCrafter.GenericCrafterBuild;
import mindustry.world.draw.DrawBlock;
import mindustry.world.draw.DrawDefault;
import mindustry.world.meta.Stat;

public class ModuleBlock extends Block {
    public DrawBlock drawer = new DrawDefault();

    public float speedBoost = 1.5f;
    public boolean boostDrills = true;
    public boolean boostCrafters = false;
    public boolean boostTurrets = false;
    public Color boostColor = Pal.accent;

    public ModuleBlock(String name) {
        super(name);
        update = true;
        solid = true;
        hasPower = true;
        canOverdrive = false;
    }

    @Override
    public void load() {
        super.load();
        drawer.load(this);
    }

    @Override
    public void drawPlanRegion(BuildPlan plan, Eachable<BuildPlan> list) {
        drawer.drawPlan(this, plan, list);
    }

    @Override
    public TextureRegion[] icons() {
        return drawer.finalIcons(this);
    }

    @Override
    public void setStats() {
        super.setStats();
        stats.add(Stat.speedIncrease, "+" + (int)((speedBoost - 1f) * 100f) + "%");
    }

    @Override
    public void setBars() {
        super.setBars();
        addBar("boost", (ModuleBuild entity) -> new Bar(
                () -> Core.bundle.format("bar.boost", (int)((entity.currentBoost() - 1f) * 100f)),
                () -> boostColor,
                () -> entity.efficiency
        ));
    }

    public boolean canBoost(Building other) {
        if (other == null || !other.block.canOverdrive) return false;
        if (boostDrills && other instanceof DrillBuild) return true;
        if (boostCrafters && other instanceof GenericCrafterBuild) return true;
        if (boostTurrets && other instanceof TurretBuild) return true;
        return false;
    }

    public class ModuleBuild extends Building {
        public float warmup = 0f;
        public float totalProgress = 0f;

        // Кэш подходящих соседних построек (обновляется только при изменении окружения)
      private final Seq<Building> targets = new Seq<>(false, 4, Building.class);

        public float currentBoost() {
            return 1f + (speedBoost - 1f) * efficiency;
        }

        @Override
        public void onProximityUpdate() {
            super.onProximityUpdate();
            targets.clear();
            for (int i = 0, n = proximity.size; i < n; i++) {
                Building other = proximity.get(i);
                if (other.team == team && canBoost(other)) {
                    targets.add(other);
                }
            }
        }

        @Override
        public void updateTile() {
            float eff = efficiency;
            warmup = Mathf.approachDelta(warmup, eff, 0.05f);
            totalProgress += warmup * Time.delta;

            if (eff > 0.01f && targets.size > 0) {
                float boost = 1f + (speedBoost - 1f) * eff;
                Building[] items = targets.items;
                for (int i = 0, n = targets.size; i < n; i++) {
                    items[i].applyBoost(boost, 5f);
                }
            }
        }

        @Override
        public float warmup() {
            return warmup;
        }

        @Override
        public float totalProgress() {
            return totalProgress;
        }

        @Override
        public void draw() {
            drawer.draw(this);

            float eff = efficiency;
            if (eff > 0.01f && targets.size > 0) {
                Draw.z(Layer.blockOver);
                Draw.color(boostColor, eff * (0.6f + Mathf.absin(Time.time, 8f, 0.3f)));
                Lines.stroke(1.2f);
                Building[] items = targets.items;
                for (int i = 0, n = targets.size; i < n; i++) {
                    Building other = items[i];
                    Lines.line(x, y, other.x, other.y);
                }
                Draw.color();
            }
        }
    }
}
