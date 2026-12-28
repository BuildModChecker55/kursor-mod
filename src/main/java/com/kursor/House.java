package com.kursor;

import static com.kursor.Brain.*;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Rumah papan 5x5 dengan pintu, jendela, dan atap. Butuh sekitar 110 papan (boleh dari kayu log). */
final class House {
    static final int NEED = 110;
    private final Deque<BlockPos> plan = new ArrayDeque<>();
    private BlockPos door;
    boolean built;

    void reset() { plan.clear(); door = null; built = false; }

    void next(Brain br, Cursor c, ServerPlayer p, ServerLevel l) {
        if (built) return;
        if (plan.isEmpty() && door == null) {
            int wood = count(p, s -> s.is(ItemTags.PLANKS)) + 4 * count(p, s -> s.is(ItemTags.LOGS));
            if (wood < NEED) return;
            BlockPos o = br.nearest(p, 2, b -> fits(l, b, p));
            if (o == null) return;
            for (int y = 0; y <= 4; y++)
                for (int x = 0; x < 5; x++)
                    for (int z = 0; z < 5; z++) {
                        boolean edge = x == 0 || x == 4 || z == 0 || z == 4;
                        boolean window = y == 2 && (x == 2 || z == 2) && !(z == 0);
                        boolean gap = z == 0 && x == 2 && (y == 1 || y == 2);
                        if ((y == 0 || y == 4 || edge) && !window && !gap) plan.add(o.offset(x, y, z));
                    }
            door = o.offset(2, 1, 0);
        }
        c.block = plan.isEmpty() ? door : plan.poll();
    }

    /** Tanah padat dan ruang 5x5x5 kosong, tidak menimpa pemain. */
    private boolean fits(ServerLevel l, BlockPos o, ServerPlayer p) {
        if (Math.abs(p.getX() - o.getX() - 2) < 4 && Math.abs(p.getZ() - o.getZ() - 2) < 4) return false;
        for (int x = 0; x < 5; x++)
            for (int z = 0; z < 5; z++) {
                if (!l.getBlockState(o.offset(x, -1, z)).isSolidRender()) return false;
                for (int y = 0; y <= 4; y++)
                    if (!l.getBlockState(o.offset(x, y, z)).canBeReplaced()
                            || !l.getFluidState(o.offset(x, y, z)).isEmpty()) return false;
            }
        return true;
    }

    private boolean planks(ServerPlayer p, int n) {
        while (count(p, s -> s.is(ItemTags.PLANKS)) < n && count(p, s -> s.is(ItemTags.LOGS)) > 0) {
            take(p, s -> s.is(ItemTags.LOGS), 1);
            give(p, Items.OAK_PLANKS, 4);
        }
        if (count(p, s -> s.is(ItemTags.PLANKS)) < n) return false;
        take(p, s -> s.is(ItemTags.PLANKS), n);
        return true;
    }

    void place(Cursor c, ServerPlayer p, ServerLevel l) {
        BlockPos b = c.block;
        if (b == null || door == null) return;
        if (b.equals(door)) {
            if (!plan.isEmpty() || !planks(p, 6)) return;
            var d = Blocks.OAK_DOOR.defaultBlockState();
            l.setBlock(b, d, 3);
            l.setBlock(b.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
            built = true;
            door = null;
        } else if (l.getBlockState(b).canBeReplaced()) {
            if (planks(p, 1)) l.setBlock(b, Blocks.OAK_PLANKS.defaultBlockState(), 3);
            else plan.addFirst(b);
        }
    }
}
