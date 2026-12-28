package com.kursor;

import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Logika server: setiap kursor cari target, terbang ke sana, lalu bekerja. */
public class Brain {
    static final int RADIUS = 10;
    final List<Cursor> cursors = new ArrayList<>();
    final EnumSet<Job> active = EnumSet.complementOf(EnumSet.of(Job.GALI));
    final Deque<BlockPos> tunnel = new ArrayDeque<>();
    int perJob = 1, ticks, scans;
    boolean auto = true;
    final House house = new House();
    final java.util.EnumMap<Job, Integer> orders = new java.util.EnumMap<>(Job.class);

    boolean allowed(Job j) {
        if (j == Job.GALI) return !tunnel.isEmpty();
        return auto ? active.contains(j) : orders.getOrDefault(j, 0) > ticks;
    }

    void rebuild(ServerPlayer p) {
        cursors.clear();
        for (Job j : Job.values())
            for (int i = 0; i < perJob; i++) cursors.add(new Cursor(j, p.getEyePosition()));
    }

    void tick(ServerPlayer p) {
        ticks++;
        scans = 0;
        ServerLevel level = p.level();
        List<Cursor.View> views = new ArrayList<>();
        int i = 0;
        for (Cursor c : cursors) {
            i++;
            if (!allowed(c.job) && !(c.job == Job.GALI && c.busy())) { c.reset(0); continue; }
            if (c.rest > 0) c.rest--;
            else if (!c.busy() && scans < 6) {
                scans++;
                find(c, p, level);
                if (!c.busy()) c.rest = 30 + i % 10;
            }

            Vec3 goal;
            if (c.entity != null) goal = c.entity.position().add(0, c.entity.getBbHeight() / 2, 0);
            else if (c.block != null) goal = Vec3.atCenterOf(c.block);
            else {
                double a = i * 2.4 + ticks * 0.02;
                goal = p.getEyePosition().add(Math.cos(a) * 4, Math.sin(i * 1.7) * 1.5, Math.sin(a) * 4);
            }
            Vec3 d = goal.subtract(c.pos);
            c.pos = d.length() <= 0.8 ? goal : c.pos.add(d.normalize().scale(0.8));

            if (c.busy() && c.pos.distanceTo(goal) < 0.5) {
                if (++c.work >= (c.job == Job.RUMAH ? 3 : 15)) {
                    act(c, p, level);
                    level.sendParticles(ParticleTypes.END_ROD, goal.x, goal.y, goal.z, 6, 0.2, 0.2, 0.2, 0.02);
                    level.playSound(null, BlockPos.containing(goal), SoundEvents.EXPERIENCE_ORB_PICKUP,
                            SoundSource.PLAYERS, 0.15f, 1.6f);
                    c.reset(c.entity == p ? 60 : c.job == Job.RUMAH ? 2 : 10);
                }
            }
            if (c.busy() && goal.distanceTo(p.position()) > 40) c.reset(0);
            views.add(new Cursor.View(c.job, c.pos, c.work / 15f, c.busy()));
        }
        KursorMod.views = List.copyOf(views);
    }

    private boolean taken(BlockPos b, Entity e) {
        return cursors.stream().anyMatch(o -> (b != null && b.equals(o.block)) || (e != null && e == o.entity));
    }

    BlockPos nearest(ServerPlayer p, int dy, Predicate<BlockPos> ok) {
        BlockPos o = p.blockPosition();
        BlockPos best = null;
        for (BlockPos b : BlockPos.betweenClosed(o.offset(-RADIUS, -dy, -RADIUS), o.offset(RADIUS, dy, RADIUS))) {
            if ((best == null || b.distSqr(o) < best.distSqr(o)) && ok.test(b) && !taken(b, null)) best = b.immutable();
        }
        return best;
    }

    <T extends Entity> Entity entity(ServerPlayer p, Class<T> type, Predicate<T> ok) {
        AABB box = p.getBoundingBox().inflate(RADIUS);
        return p.level().getEntitiesOfClass(type, box, e -> e.isAlive() && ok.test(e) && !taken(null, e))
                .stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
    }

    static boolean ore(BlockState s) {
        return s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
                || s.is(BlockTags.GOLD_ORES) || s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES)
                || s.is(BlockTags.LAPIS_ORES) || s.is(BlockTags.REDSTONE_ORES);
    }

    /** Hanya pohon alami (ada daun asli), supaya rumah kayu tidak ikut ditebang. */
    private boolean tree(ServerLevel level, BlockPos b) {
        if (!level.getBlockState(b).is(BlockTags.LOGS)) return false;
        for (int y = 1; y <= 8; y++)
            for (BlockPos q : BlockPos.betweenClosed(b.offset(-1, y, -1), b.offset(1, y, 1))) {
                BlockState s = level.getBlockState(q);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(BlockStateProperties.PERSISTENT)
                        && !s.getValue(BlockStateProperties.PERSISTENT)) return true;
            }
        return false;
    }

    static int count(ServerPlayer p, Predicate<ItemStack> ok) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (ok.test(s)) n += s.getCount();
        }
        return n;
    }

    static ItemStack first(ServerPlayer p, Predicate<ItemStack> ok) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && ok.test(s)) return s;
        }
        return ItemStack.EMPTY;
    }

    static void take(ServerPlayer p, Predicate<ItemStack> ok, int n) {
        while (n > 0) {
            ItemStack s = first(p, ok);
            if (s.isEmpty()) return;
            int t = Math.min(n, s.getCount());
            s.shrink(t);
            n -= t;
        }
    }

    static void give(ServerPlayer p, Item item, int n) {
        p.getInventory().placeItemBackInInventory(new ItemStack(item, n));
    }

    private static boolean food(ItemStack s) {
        return s.is(Items.BREAD) || s.is(Items.COOKED_BEEF) || s.is(Items.COOKED_PORKCHOP)
                || s.is(Items.COOKED_CHICKEN) || s.is(Items.APPLE) || s.is(Items.COOKED_COD);
    }

    private void find(Cursor c, ServerPlayer p, ServerLevel level) {
        Extra.find(this, c, p, level);
        switch (c.job) {
            case TAMBANG -> c.block = nearest(p, 6, b -> ore(level.getBlockState(b)));
            case TEBANG -> c.block = nearest(p, 4, b -> tree(level, b));
            case PANEN -> c.block = nearest(p, 3, b -> level.getBlockState(b).getBlock() instanceof CropBlock crop
                    && crop.isMaxAge(level.getBlockState(b)));
            case PUNGUT -> c.entity = entity(p, ItemEntity.class, e -> true);
            case TEMPUR -> c.entity = entity(p, Monster.class, e -> true);
            case TERNAK -> c.entity = entity(p, Animal.class, a -> a.getAge() == 0 && a.canFallInLove()
                    && !first(p, a::isFood).isEmpty());
            case CUKUR -> c.entity = entity(p, Animal.class, a -> a instanceof Shearable s && s.readyForShearing());
            case OBOR -> {
                if (count(p, s -> s.is(Items.TORCH)) > 0)
                    c.block = nearest(p, 2, b -> level.getBlockState(b).isAir()
                            && level.getBrightness(LightLayer.BLOCK, b) < 4 && level.getBrightness(LightLayer.SKY, b) < 4
                            && Blocks.TORCH.defaultBlockState().canSurvive(level, b));
            }
            case TANAM -> {
                if (count(p, s -> s.is(ItemTags.SAPLINGS)) > 0)
                    c.block = nearest(p, 2, b -> level.getBlockState(b).isAir() && b.distSqr(p.blockPosition()) > 9
                            && Blocks.OAK_SAPLING.defaultBlockState().canSurvive(level, b) && level.canSeeSky(b)
                            && BlockPos.betweenClosedStream(b.offset(-3, 0, -3), b.offset(3, 1, 3)).noneMatch(q ->
                                level.getBlockState(q).is(BlockTags.SAPLINGS) || level.getBlockState(q).is(BlockTags.LOGS)));
            }
            case PANCING -> {
                if (ticks % 200 < 40) c.block = nearest(p, 3, b -> level.getBlockState(b).is(Blocks.WATER));
            }
            case CRAFT, MASAK, MAKAN, SEMBUH -> c.entity = p;
            case SIMPAN -> {
                if (p.getInventory().getFreeSlot() < 0)
                    c.block = nearest(p, 3, b -> level.getBlockEntity(b) instanceof Container);
            }
            case GALI -> {
                while (!tunnel.isEmpty() && c.block == null) {
                    BlockPos b = tunnel.poll();
                    BlockState s = level.getBlockState(b);
                    boolean wet = !s.getFluidState().isEmpty() || java.util.Arrays.stream(net.minecraft.core.Direction.values())
                            .anyMatch(d -> !level.getFluidState(b.relative(d)).isEmpty());
                    if (!s.isAir() && !wet && s.getDestroySpeed(level, b) >= 0 && level.getBlockEntity(b) == null) c.block = b;
                }
            }
            default -> {}
        }
    }

    private void act(Cursor c, ServerPlayer p, ServerLevel level) {
        BlockPos b = c.block;
        Extra.act(this, c, p, level);
        switch (c.job) {
            case TAMBANG, GALI -> level.destroyBlock(b, true, p);
            case TEBANG -> {
                Deque<BlockPos> q = new ArrayDeque<>(List.of(b));
                int n = 0;
                while (!q.isEmpty() && n < 64) {
                    BlockPos at = q.poll();
                    if (!level.getBlockState(at).is(BlockTags.LOGS)) continue;
                    level.destroyBlock(at, true, p);
                    n++;
                    BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 1, 1)).forEach(x -> q.add(x.immutable()));
                }
            }
            case PANEN -> {
                if (level.getBlockState(b).getBlock() instanceof CropBlock crop) {
                    level.destroyBlock(b, true, p);
                    level.setBlock(b, crop.defaultBlockState(), 3);
                }
            }
            case PUNGUT -> {
                if (c.entity instanceof ItemEntity item && item.isAlive()) {
                    ItemStack s = item.getItem();
                    p.getInventory().add(s);
                    if (s.isEmpty()) item.discard();
                }
            }
            case TEMPUR -> {
                if (c.entity instanceof Monster m && m.isAlive())
                    m.hurtServer(level, level.damageSources().playerAttack(p), 8f);
            }
            case TERNAK -> {
                if (c.entity instanceof Animal a && a.canFallInLove()) {
                    ItemStack s = first(p, a::isFood);
                    if (!s.isEmpty()) { s.shrink(1); a.setInLove(p); }
                }
            }
            case CUKUR -> {
                if (c.entity instanceof Shearable s && s.readyForShearing())
                    s.shear(level, SoundSource.PLAYERS, new ItemStack(Items.SHEARS));
            }
            case OBOR -> {
                if (level.getBlockState(b).isAir() && count(p, s -> s.is(Items.TORCH)) > 0) {
                    take(p, s -> s.is(Items.TORCH), 1);
                    level.setBlock(b, Blocks.TORCH.defaultBlockState(), 3);
                }
            }
            case TANAM -> {
                ItemStack s = first(p, x -> x.is(ItemTags.SAPLINGS));
                if (level.getBlockState(b).isAir() && s.getItem() instanceof BlockItem bi) {
                    level.setBlock(b, bi.getBlock().defaultBlockState(), 3);
                    s.shrink(1);
                }
            }
            case PANCING -> give(p, level.random.nextInt(3) == 0 ? Items.SALMON : Items.COD, 1);
            case CRAFT -> craft(p);
            case MASAK -> {
                smelt(p, Items.RAW_IRON, Items.IRON_INGOT);
                smelt(p, Items.RAW_GOLD, Items.GOLD_INGOT);
                smelt(p, Items.RAW_COPPER, Items.COPPER_INGOT);
                smelt(p, Items.BEEF, Items.COOKED_BEEF);
                smelt(p, Items.PORKCHOP, Items.COOKED_PORKCHOP);
                smelt(p, Items.CHICKEN, Items.COOKED_CHICKEN);
                smelt(p, Items.COD, Items.COOKED_COD);
            }
            case MAKAN -> {
                ItemStack s = first(p, Brain::food);
                var f = s.get(DataComponents.FOOD);
                if (p.getFoodData().needsFood() && f != null) { p.getFoodData().eat(f); s.shrink(1); }
            }
            case SEMBUH -> p.heal(1f);
            case SIMPAN -> {
                if (level.getBlockEntity(b) instanceof Container box) {
                    var inv = p.getInventory();
                    int slot = 9;
                    for (int i = 0; i < box.getContainerSize() && slot < 36; i++) {
                        if (!box.getItem(i).isEmpty()) continue;
                        while (slot < 36 && inv.getItem(slot).isEmpty()) slot++;
                        if (slot < 36) box.setItem(i, inv.removeItemNoUpdate(slot++));
                    }
                    box.setChanged();
                }
            }
            default -> {}
        }
    }

    private void craft(ServerPlayer p) {
        ItemStack log = first(p, s -> s.is(ItemTags.LOGS));
        if (!log.isEmpty() && count(p, s -> s.is(ItemTags.PLANKS)) < 32) {
            String name = BuiltInRegistries.ITEM.getKey(log.getItem()).getPath()
                    .replace("stripped_", "").replaceAll("_(log|wood|stem|hyphae)$", "_planks");
            Item planks = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name));
            if (name.endsWith("_planks") && planks != Items.AIR) { log.shrink(1); give(p, planks, 4); }
        }
        if (count(p, s -> s.is(Items.STICK)) < 16 && count(p, s -> s.is(ItemTags.PLANKS)) >= 2) {
            take(p, s -> s.is(ItemTags.PLANKS), 2);
            give(p, Items.STICK, 4);
        }
        if (count(p, s -> s.is(Items.TORCH)) < 32 && count(p, s -> s.is(Items.STICK)) >= 1
                && count(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) >= 1) {
            take(p, s -> s.is(Items.STICK), 1);
            take(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1);
            give(p, Items.TORCH, 4);
        }
        if (count(p, s -> s.is(Items.WHEAT)) >= 3) {
            take(p, s -> s.is(Items.WHEAT), 3);
            give(p, Items.BREAD, 1);
        }
    }

    private void smelt(ServerPlayer p, Item in, Item out) {
        Predicate<ItemStack> fuel = s -> s.is(Items.COAL) || s.is(Items.CHARCOAL);
        if (count(p, s -> s.is(in)) >= 8 && count(p, fuel) >= 1) {
            take(p, s -> s.is(in), 8);
            take(p, fuel, 1);
            give(p, out, 8);
        }
    }
}
