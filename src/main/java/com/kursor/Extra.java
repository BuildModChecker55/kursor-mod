package com.kursor;

import static com.kursor.Brain.*;

import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/** 20 pekerjaan tambahan. */
final class Extra {
    private static boolean has(ServerPlayer p, Item i) { return count(p, s -> s.is(i)) > 0; }

    private static boolean meatLow(ServerPlayer p) {
        return count(p, s -> s.is(Items.BEEF) || s.is(Items.PORKCHOP) || s.is(Items.CHICKEN)
                || s.is(Items.COOKED_BEEF) || s.is(Items.COOKED_PORKCHOP) || s.is(Items.COOKED_CHICKEN)) < 16;
    }

    private static boolean farmAnimal(Animal a) {
        var t = a.getType();
        return t == EntityType.COW || t == EntityType.PIG || t == EntityType.CHICKEN || t == EntityType.SHEEP;
    }

    static void find(Brain br, Cursor c, ServerPlayer p, ServerLevel l) {
        switch (c.job) {
            case ALAT, ARMOR, PAKAI, PERBAIKI, PETI -> c.entity = p;
            case RUMAH -> br.house.next(br, c, p, l);
            case BERBURU -> {
                if (meatLow(p)) c.entity = br.entity(p, Animal.class, a -> farmAnimal(a) && a.getAge() == 0 && !a.hasCustomName()
                        && l.getEntitiesOfClass(Animal.class, a.getBoundingBox().inflate(16), o -> o.getType() == a.getType()).size() > 2);
            }
            case PANAH -> c.entity = br.entity(p, Monster.class, m -> m.distanceTo(p) > 5 && p.hasLineOfSight(m));
            case PENJAGA -> c.entity = br.entity(p, Monster.class, m -> m.distanceTo(p) <= 5);
            case PADAMKAN -> c.block = br.nearest(p, 3, b -> l.getBlockState(b).is(BlockTags.FIRE));
            case TIMBUN -> {
                if (has(p, Items.COBBLESTONE)) c.block = br.nearest(p, 2, b -> b.distSqr(p.blockPosition()) <= 36
                        && l.getBlockState(b).is(Blocks.LAVA));
            }
            case RUMPUT -> c.block = br.nearest(p, 2, b -> {
                BlockState s = l.getBlockState(b);
                return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN);
            });
            case BUNGA -> c.block = br.nearest(p, 2, b -> l.getBlockState(b).is(BlockTags.SMALL_FLOWERS));
            case PASIR -> {
                if (count(p, s -> s.is(Items.SAND)) < 64) c.block = br.nearest(p, 2,
                        b -> b.getY() >= p.getBlockY() && l.getBlockState(b).is(Blocks.SAND));
            }
            case TEBU -> c.block = br.nearest(p, 3, b -> l.getBlockState(b).is(Blocks.SUGAR_CANE)
                    && l.getBlockState(b.below()).is(Blocks.SUGAR_CANE));
            case LABU -> c.block = br.nearest(p, 3, b -> l.getBlockState(b).is(Blocks.MELON) || l.getBlockState(b).is(Blocks.PUMPKIN));
            case BONEMEAL -> {
                if (has(p, Items.BONE_MEAL) || has(p, Items.BONE)) c.block = br.nearest(p, 3, b -> {
                    BlockState s = l.getBlockState(b);
                    return s.getBlock() instanceof CropBlock crop && !crop.isMaxAge(s);
                });
            }
            case BENIH -> {
                if (has(p, Items.WHEAT_SEEDS)) c.block = br.nearest(p, 3,
                        b -> l.getBlockState(b).isAir() && l.getBlockState(b.below()).is(Blocks.FARMLAND));
            }
            case CANGKUL -> {
                if (count(p, s -> s.is(ItemTags.HOES)) > 0) c.block = br.nearest(p, 2,
                        b -> (l.getBlockState(b).is(Blocks.DIRT) || l.getBlockState(b).is(Blocks.GRASS_BLOCK))
                        && l.getBlockState(b.above()).isAir()
                        && BlockPos.betweenClosedStream(b.offset(-3, 0, -3), b.offset(3, 0, 3))
                                .anyMatch(q -> l.getBlockState(q).is(Blocks.WATER)));
            }
            case XP -> c.entity = br.entity(p, ExperienceOrb.class, o -> true);
            default -> {}
        }
    }

    static void act(Brain br, Cursor c, ServerPlayer p, ServerLevel l) {
        BlockPos b = c.block;
        switch (c.job) {
            case ALAT -> tools(p);
            case ARMOR -> {
                armor(p, Items.IRON_CHESTPLATE, 8, EquipmentSlot.CHEST);
                armor(p, Items.IRON_LEGGINGS, 7, EquipmentSlot.LEGS);
                armor(p, Items.IRON_HELMET, 5, EquipmentSlot.HEAD);
                armor(p, Items.IRON_BOOTS, 4, EquipmentSlot.FEET);
            }
            case PAKAI -> {
                for (int i = 0; i < 36; i++) {
                    ItemStack s = p.getInventory().getItem(i);
                    var eq = s.get(DataComponents.EQUIPPABLE);
                    if (eq != null && eq.slot().isArmor() && p.getItemBySlot(eq.slot()).isEmpty())
                        p.setItemSlot(eq.slot(), s.split(1));
                }
            }
            case PERBAIKI -> {
                ItemStack s = first(p, x -> x.isDamageableItem() && x.getDamageValue() > x.getMaxDamage() / 2);
                if (!s.isEmpty() && has(p, Items.IRON_INGOT)) {
                    take(p, x -> x.is(Items.IRON_INGOT), 1);
                    s.setDamageValue(Math.max(0, s.getDamageValue() - s.getMaxDamage() / 4));
                }
            }
            case PETI -> {
                station(p, Items.CRAFTING_TABLE, x -> x.is(ItemTags.PLANKS), 4);
                station(p, Items.CHEST, x -> x.is(ItemTags.PLANKS), 8);
                station(p, Items.FURNACE, x -> x.is(Items.COBBLESTONE), 8);
            }
            case RUMAH -> br.house.place(c, p, l);
            case BERBURU, PANAH -> {
                if (c.entity != null && c.entity.isAlive() && c.entity instanceof net.minecraft.world.entity.LivingEntity m)
                    m.hurtServer(l, l.damageSources().playerAttack(p), 8f);
            }
            case PENJAGA -> {
                if (c.entity instanceof Monster m && m.isAlive()) {
                    m.knockback(1.2, p.getX() - m.getX(), p.getZ() - m.getZ());
                    m.hurtMarked = true;
                }
            }
            case PADAMKAN -> { l.removeBlock(b, false); p.clearFire(); }
            case TIMBUN -> {
                if (l.getBlockState(b).is(Blocks.LAVA) && has(p, Items.COBBLESTONE)) {
                    take(p, x -> x.is(Items.COBBLESTONE), 1);
                    l.setBlock(b, Blocks.COBBLESTONE.defaultBlockState(), 3);
                }
            }
            case RUMPUT, BUNGA, PASIR, TEBU, LABU -> l.destroyBlock(b, true, p);
            case BONEMEAL -> {
                BlockState s = l.getBlockState(b);
                if (!has(p, Items.BONE_MEAL) && has(p, Items.BONE)) {
                    take(p, x -> x.is(Items.BONE), 1);
                    give(p, Items.BONE_MEAL, 3);
                }
                if (s.getBlock() instanceof CropBlock crop && !crop.isMaxAge(s) && has(p, Items.BONE_MEAL)) {
                    take(p, x -> x.is(Items.BONE_MEAL), 1);
                    crop.performBonemeal(l, l.getRandom(), b, s);
                }
            }
            case BENIH -> {
                if (l.getBlockState(b).isAir() && has(p, Items.WHEAT_SEEDS)) {
                    take(p, x -> x.is(Items.WHEAT_SEEDS), 1);
                    l.setBlock(b, Blocks.WHEAT.defaultBlockState(), 3);
                }
            }
            case CANGKUL -> l.setBlock(b, Blocks.FARMLAND.defaultBlockState(), 3);
            case XP -> {
                if (c.entity != null) c.entity.teleportTo(p.getX(), p.getY(), p.getZ());
            }
            default -> {}
        }
    }

    private static void station(ServerPlayer p, Item out, Predicate<ItemStack> in, int n) {
        if (!has(p, out) && count(p, in) >= n + 8) { take(p, in, n); give(p, out, 1); }
    }

    private static void armor(ServerPlayer p, Item item, int iron, EquipmentSlot slot) {
        if (p.getItemBySlot(slot).isEmpty() && !has(p, item) && count(p, s -> s.is(Items.IRON_INGOT)) >= iron) {
            take(p, s -> s.is(Items.IRON_INGOT), iron);
            give(p, item, 1);
        }
    }

    private static void tools(ServerPlayer p) {
        tool(p, ItemTags.PICKAXES, Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE);
        tool(p, ItemTags.SWORDS, Items.IRON_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD);
        tool(p, ItemTags.AXES, Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE);
        tool(p, ItemTags.SHOVELS, Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL);
        tool(p, ItemTags.HOES, Items.IRON_HOE, Items.STONE_HOE, Items.WOODEN_HOE);
    }

    private static void tool(ServerPlayer p, TagKey<Item> kind, Item iron, Item stone, Item wood) {
        if (count(p, s -> s.is(kind)) > 0 || count(p, s -> s.is(Items.STICK)) < 2) return;
        Item out;
        if (count(p, s -> s.is(Items.IRON_INGOT)) >= 3) { take(p, s -> s.is(Items.IRON_INGOT), 3); out = iron; }
        else if (count(p, s -> s.is(Items.COBBLESTONE)) >= 3) { take(p, s -> s.is(Items.COBBLESTONE), 3); out = stone; }
        else if (count(p, s -> s.is(ItemTags.PLANKS)) >= 3) { take(p, s -> s.is(ItemTags.PLANKS), 3); out = wood; }
        else return;
        take(p, s -> s.is(Items.STICK), 2);
        give(p, out, 1);
    }
}
