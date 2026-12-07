package com.disaster.disaster.impl;

import com.disaster.disaster.Disaster;
import com.disaster.disaster.DisasterContext;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;

/** 水位/岩浆位逐层上涨的共用实现：按预算逐列填空气，填完一层等几秒再升。 */
abstract class RisingFluidDisaster implements Disaster {

    private final Material fluid;
    private int riseInterval;

    private int currentY;
    private int cursorX;
    private int cursorZ;
    private int timer;
    private int nextLayerAt;

    RisingFluidDisaster(Material fluid) {
        this.fluid = fluid;
    }

    @Override
    public void start(DisasterContext ctx) {
        currentY = ctx.arena().getMinY() + 1;
        cursorX = ctx.arena().getMinX();
        cursorZ = ctx.arena().getMinZ();
        timer = 0;
        riseInterval = Math.max(1, ctx.extraInt("rise-interval-seconds", 4));
        nextLayerAt = 0;
    }

    @Override
    public void pulse(DisasterContext ctx) {
        timer++;
        if (timer < nextLayerAt) {
            return;
        }
        World world = ctx.arena().getWorld();
        if (world == null) {
            return;
        }
        int maxY = ctx.arena().getMaxY();
        if (currentY > maxY) {
            return;
        }
        int budget = Math.max(1, ctx.extraInt("blocks-per-pulse", ctx.blocksPerPulse()));
        int inspected = 0;
        while (budget > 0 && inspected < budget * 8) {
            Block block = world.getBlockAt(cursorX, currentY, cursorZ);
            if (block.getType().isAir()) {
                block.setType(fluid, false);
                budget--;
            }
            inspected++;
            cursorZ++;
            if (cursorZ > ctx.arena().getMaxZ()) {
                cursorZ = ctx.arena().getMinZ();
                cursorX++;
                if (cursorX > ctx.arena().getMaxX()) {
                    cursorX = ctx.arena().getMinX();
                    currentY++;
                    nextLayerAt = timer + riseInterval;
                    return;
                }
            }
        }
    }
}
