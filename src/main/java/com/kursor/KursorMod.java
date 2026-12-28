package com.kursor;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public class KursorMod implements ModInitializer {
    /** Dibaca HUD. Berbagi memori ini hanya berlaku untuk singleplayer / host LAN. */
    public static volatile List<Cursor.View> views = List.of();
    private static final Map<UUID, Brain> brains = new HashMap<>();

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> brains.forEach((id, brain) -> {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null && p.isAlive() && !p.isSpectator()) brain.tick(p);
        }));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> { brains.clear(); views = List.of(); });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> {
            d.register(literal("start").then(literal("pintar").executes(c -> mode(c.getSource().getPlayerOrException(), true))));
            d.register(literal("stop").then(literal("pintar").executes(c -> mode(c.getSource().getPlayerOrException(), false))));
        });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> d.register(literal("kursor")
            .then(literal("on").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Brain b = new Brain();
                b.rebuild(p);
                brains.put(p.getUUID(), b);
                return say(p, "§aKursor pintar AKTIF! " + b.cursors.size() + " kursor siap bekerja.");
            }))
            .then(literal("off").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                brains.remove(p.getUUID());
                views = List.of();
                return say(p, "§cKursor dimatikan.");
            }))
            .then(literal("jumlah").then(argument("n", IntegerArgumentType.integer(1, 10)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Brain b = brains.get(p.getUUID());
                if (b == null) return say(p, "Ketik /kursor on dulu.");
                b.perJob = IntegerArgumentType.getInteger(c, "n");
                b.rebuild(p);
                return say(p, "Sekarang " + b.cursors.size() + " kursor.");
            })))
            .then(literal("kerja").then(argument("nama", StringArgumentType.word())
                .suggests((c, sb) -> { for (Job j : Job.values()) sb.suggest(j.name().toLowerCase()); return sb.buildFuture(); })
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Brain b = brains.get(p.getUUID());
                    if (b == null) return say(p, "Ketik /kursor on dulu.");
                    try {
                        Job j = Job.valueOf(StringArgumentType.getString(c, "nama").toUpperCase(Locale.ROOT));
                        boolean on = !b.active.remove(j) && b.active.add(j);
                        b.cursors.stream().filter(x -> x.job == j).forEach(x -> x.reset(0));
                        return say(p, j.name() + (on ? " §aON" : " §cOFF"));
                    } catch (IllegalArgumentException e) {
                        return say(p, "Kerja tidak dikenal. Tekan TAB untuk daftar.");
                    }
                })))
            .then(literal("suruh").then(argument("nama", StringArgumentType.word())
                .suggests((c, sb) -> { sb.suggest("semua"); for (Job j : Job.values()) sb.suggest(j.name().toLowerCase()); return sb.buildFuture(); })
                .executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    Brain b = brains.get(p.getUUID());
                    if (b == null) return say(p, "Ketik /kursor on dulu.");
                    String n = StringArgumentType.getString(c, "nama").toUpperCase(Locale.ROOT);
                    int found = 0;
                    for (Job j : Job.values())
                        if (n.equals("SEMUA") || n.equals(j.name())) {
                            b.orders.put(j, b.ticks + 1200);
                            if (j == Job.RUMAH && b.house.built) b.house.reset();
                            found++;
                        }
                    if (found == 0) return say(p, "Kerja tidak dikenal. Tekan TAB untuk daftar.");
                    return say(p, b.auto ? "Sedang mode pintar. Ketik /stop pintar untuk mode disuruh." : "Siap! Dikerjakan 1 menit.");
                })))
            .then(literal("gali").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Brain b = brains.get(p.getUUID());
                if (b == null) return say(p, "Ketik /kursor on dulu.");
                var dir = p.getDirection();
                b.tunnel.clear();
                for (int i = 1; i <= 20; i++)
                    for (int w = -1; w <= 1; w++)
                        for (int h = 0; h < 3; h++) {
                            BlockPos at = p.blockPosition().relative(dir, i).relative(dir.getClockWise(), w).above(h);
                            b.tunnel.add(at);
                        }
                return say(p, "Menggali terowongan 3x3 sepanjang 20 blok.");
            }))));
    }

    private static int mode(ServerPlayer p, boolean auto) {
        Brain b = brains.computeIfAbsent(p.getUUID(), id -> {
            Brain n = new Brain();
            n.rebuild(p);
            return n;
        });
        b.auto = auto;
        b.orders.clear();
        b.tunnel.clear();
        return say(p, auto ? "§aMode PINTAR: kursor bekerja sendiri."
                : "§eMode DISURUH: perintahkan dengan /kursor suruh <kerja>.");
    }

    private static int say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), false);
        return 1;
    }
}
