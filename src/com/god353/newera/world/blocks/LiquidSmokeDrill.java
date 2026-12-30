package com.god353.newera.world.blocks;

import arc.graphics.Color;
import arc.math.Mathf;
import arc.struct.ObjectFloatMap;
import arc.struct.ObjectMap;
import arc.util.Nullable;
import mindustry.Vars;
import mindustry.content.Fx;
import mindustry.entities.Effect;
import mindustry.gen.Building;
import mindustry.type.Liquid;
import mindustry.world.Block;
import mindustry.world.blocks.production.Drill;
import mindustry.world.consumers.ConsumeLiquidBase;
import mindustry.world.meta.Stat;
import mindustry.world.meta.StatUnit;

public class LiquidSmokeDrill extends Drill {
    // Эффект, когда жидкости в буре НЕТ (сухое бурение)
    public Effect dryEffect = Fx.pulverizeSmall;
    public float dryEffectChance = 0.04f;

    // Базовый эффект, когда жидкость ЕСТЬ
    public Effect wetEffect = Fx.steam;
    public float wetEffectChance = 0.08f;
    public boolean tintWithLiquid = true;

    // Индивидуальные эффекты дыма для конкретных жидкостей (парсятся из HJSON)
    public ObjectMap<Liquid, Effect> liquidEffects = new ObjectMap<>();

    // Карта ускорителей: Жидкость -> Множитель скорости (парсятся из HJSON)
    public ObjectFloatMap<Liquid> liquidBoosts = new ObjectFloatMap<>();

    // Базовый расход жидкости в тик
    public float boosterLiquidAmount = 0.1f;

    // Индивидуальный расход для конкретных жидкостей в тик (парсятся из HJSON)
    public ObjectFloatMap<Liquid> liquidAmounts = new ObjectFloatMap<>();

    // Плоские таблицы поиска по liquid.id для O(1) доступа без хэш-лукапов
    private float[] boostById = new float[0];
    private float[] amountById = new float[0];
    private Effect[] effectById = new Effect[0];
    private boolean hasMultiBoost = false;
    private float spawnRadius = 0f;

    public LiquidSmokeDrill(String name) {
        super(name);
        updateEffect = Fx.none;
    }

    public float getLiquidAmount(Liquid liq) {
        if (liq == null) return boosterLiquidAmount;
        if (amountById != null && liq.id >= 0 && liq.id < amountById.length) {
            return amountById[liq.id];
        }
        return liquidAmounts.get(liq, boosterLiquidAmount);
    }

    @Override
    public void init() {
        int totalLiquids = Vars.content.liquids().size;
        boostById = new float[totalLiquids];
        amountById = new float[totalLiquids];
        effectById = new Effect[totalLiquids];

        for (int i = 0; i < totalLiquids; i++) {
            boostById[i] = 1f;
            amountById[i] = boosterLiquidAmount;
            effectById[i] = wetEffect;
        }

        for (ObjectFloatMap.Entry<Liquid> entry : liquidBoosts) {
            if (entry.key != null) {
                boostById[entry.key.id] = entry.value;
            }
        }
        for (ObjectFloatMap.Entry<Liquid> entry : liquidAmounts) {
            if (entry.key != null) {
                amountById[entry.key.id] = entry.value;
            }
        }
        for (ObjectMap.Entry<Liquid, Effect> entry : liquidEffects) {
            if (entry.key != null && entry.value != null) {
                effectById[entry.key.id] = entry.value;
            }
        }

        hasMultiBoost = !liquidBoosts.isEmpty();

        if (hasMultiBoost) {
            consume(new ConsumeLiquidBase(boosterLiquidAmount) {
                {
                    booster = true;
                    optional = true;
                }

                @Override
                public boolean consumes(Liquid liquid) {
                    return liquid != null && liquid.id < boostById.length && boostById[liquid.id] > 1f;
                }

                @Override
                public void apply(Block block) {
                    block.hasLiquids = true;
                    for (ObjectFloatMap.Entry<Liquid> entry : liquidBoosts) {
                        if (entry.key != null) {
                            block.liquidFilter[entry.key.id] = true;
                        }
                    }
                }

                @Override
                public void update(Building b) {
                    LiquidSmokeDrillBuild drill = (LiquidSmokeDrillBuild) b;
                    Liquid current = drill.liquids.current();
                    if (current != null && boostById[current.id] > 1f) {
                        float req = drill.cachedAmount * drill.edelta();
                        float avail = drill.liquids.get(current);
                        drill.liquids.remove(current, req < avail ? req : avail);
                    }
                }

                @Override
                public float efficiency(Building b) {
                    LiquidSmokeDrillBuild drill = (LiquidSmokeDrillBuild) b;
                    Liquid current = drill.liquids.current();
                    if (current == null || boostById[current.id] <= 1f) return 0f;
                    float req = drill.cachedAmount * drill.edelta();
                    return req <= 0.0001f ? 1f : Math.min(drill.liquids.get(current) / req, 1f);
                }
            });
        }
        super.init();
        spawnRadius = size * 3.5f;
    }

    @Override
    public void setStats() {
        super.setStats();
        if (hasMultiBoost) {
            stats.remove(Stat.booster);
            stats.add(Stat.booster, table -> {
                table.row();
                for (ObjectFloatMap.Entry<Liquid> entry : liquidBoosts) {
                    Liquid liq = entry.key;
                    float mult = entry.value;
                    float perSec = getLiquidAmount(liq) * 60f;

                    table.table(row -> {
                        row.left();
                        row.image(liq.uiIcon).size(20f).padRight(6f);
                        row.add(liq.localizedName + " [accent](" + (int)(mult * 100f) + "%)[lightgray] • " +
                                arc.util.Strings.autoFixed(perSec, 1) + " " + StatUnit.perSecond.localized());
                    }).left().padBottom(4f).row();
                }
            });
        }
    }

    public class LiquidSmokeDrillBuild extends DrillBuild {
        @Nullable
        private Liquid lastLiquid = null;
        private float cachedBoost = 1f;
        public float cachedAmount = boosterLiquidAmount;
        private Effect cachedEffect = wetEffect;
        private Color cachedColor = Color.white;

        private void refreshLiquidCache(Liquid current) {
            lastLiquid = current;
            if (current != null && current.id < boostById.length) {
                int id = current.id;
                cachedBoost = boostById[id];
                cachedAmount = amountById[id];
                cachedEffect = effectById[id];
                cachedColor = tintWithLiquid ? current.color : Color.white;
            } else {
                cachedBoost = 1f;
                cachedAmount = boosterLiquidAmount;
                cachedEffect = wetEffect;
                cachedColor = Color.white;
            }
        }

        @Override
        public void updateTile() {
            Liquid currentLiq = hasLiquids ? liquids.current() : null;
            float currentAmount = currentLiq != null ? liquids.currentAmount() : 0f;

            // Обновляем кэш только при смене жидкости
            if (currentLiq != lastLiquid) {
                refreshLiquidCache(currentLiq);
            }

            if (hasMultiBoost && currentAmount > 0.01f) {
                liquidBoostIntensity = cachedBoost;
            }

            super.updateTile();

            float eff = efficiency;
            if (dominantItem != null && eff > 0.01f) {
                float r = spawnRadius;
                if (currentAmount > 0.1f) {
                    if (Mathf.chanceDelta(wetEffectChance * eff)) {
                        cachedEffect.at(
                            x + Mathf.range(r),
                            y + Mathf.range(r),
                            cachedColor
                        );
                    }
                } else if (Mathf.chanceDelta(dryEffectChance * eff)) {
                    dryEffect.at(
                        x + Mathf.range(r),
                        y + Mathf.range(r),
                        Color.white
                    );
                }
            }
        }
    }
}
