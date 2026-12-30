package com.god353.newera.planets;
import arc.graphics.Color;
import arc.util.Log;
import arc.struct.Seq;
import mindustry.content.Blocks;
import mindustry.content.Items;
import mindustry.content.Planets;
import mindustry.content.TechTree;
import mindustry.game.Team;
import mindustry.graphics.g3d.HexMesh;
import mindustry.graphics.g3d.MeshBuilder;
import mindustry.maps.planet.SerpuloPlanetGenerator;
import mindustry.type.ItemStack;
import mindustry.type.Planet;
import mindustry.world.meta.Env;
import static mindustry.graphics.g3d.PlanetRenderer.outlineColor;
import static mindustry.graphics.g3d.PlanetRenderer.outlineRad;
public class NEPlanets {
    public static Planet serpuloFragment;
    public static void load() {
        serpuloFragment = new Planet("serpulo-fragment", Planets.sun, 1f, 2) {{
            localizedName = "Осколок Серпуло";
            description = "Обломок древней планеты, покрытый руинами и опасными механизмами.";
            visible = true;
            accessible = true;
            alwaysUnlocked = true;
            allowLaunchLoadout = true;
            allowLaunchSchematics = true;
            iconColor = Color.valueOf("7595D2");
            meshLoader = () -> new HexMesh(this, 5);
            gridMeshLoader = () -> MeshBuilder.buildPlanetGrid(grid, outlineColor, outlineRad * radius * 1.05f);
            ruleSetter = r -> {
                r.waves = true;
                r.waveTeam = Team.crux;
                r.placeRangeCheck = false;
                r.hideSpawns = false;
                r.coreDestroyClear = true;
                r.loadout = Seq.with(
                        new ItemStack(Items.copper, 120),
                        new ItemStack(Items.lead, 80),
                        new ItemStack(Items.silicon, 60)
                );
            };
            generator = new SerpuloPlanetGenerator();
            atmosphereColor = Color.valueOf("7595D2");
            atmosphereRadIn = 0.02f;
            atmosphereRadOut = 0.3f;
            startSector = 15;
            defaultEnv = Env.terrestrial;
            defaultCore = Blocks.coreShard;
        }};
    }
    public static void linkTechTree() {
        TechTree.TechNode serpuloRoot = null;
        for (TechTree.TechNode node : TechTree.roots) {
            if ("serpulo".equals(node.name)) {
                serpuloRoot = node;
                break;
            }
        }
        if (serpuloRoot == null) {
            Log.err("Serpulo tech tree root not found!");
            return;
        }
        serpuloFragment.techTree = serpuloRoot;
        serpuloRoot.addPlanet(serpuloFragment);
        Log.info("Planet " + serpuloFragment.name + " now uses Serpulo tech tree.");
    }
}