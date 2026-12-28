package com.kursor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public class Cursor {
    final Job job;
    Vec3 pos;
    BlockPos block;
    Entity entity;
    int work, rest;

    Cursor(Job job, Vec3 pos) { this.job = job; this.pos = pos; }

    boolean busy() { return block != null || entity != null; }
    void reset(int cooldown) { block = null; entity = null; work = 0; rest = cooldown; }

    public record View(Job job, Vec3 pos, float progress, boolean busy) {}
}
