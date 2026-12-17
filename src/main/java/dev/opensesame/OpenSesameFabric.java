package dev.opensesame;

import eu.pb4.polymer.rsm.api.RegistrySyncUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.level.gamerules.GameRule;

import java.nio.file.Path;
import java.util.function.Predicate;

public final class OpenSesameFabric implements ModInitializer, Platform {

    private static final Predicate<CommandSourceStack> OP = Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);

    private static GameRule<Boolean> playersEditKeywords;

    @Override
    public void onInitialize() {
        Path configFile = FabricLoader.getInstance().getConfigDir().resolve(OpenSesame.MOD_ID).resolve("config.json");

        playersEditKeywords = GameRuleBuilder.forBoolean(false)
                .buildAndRegister(Identifier.fromNamespaceAndPath(OpenSesame.MOD_ID, "players_edit_keywords"));
        RegistrySyncUtils.setServerEntry(BuiltInRegistries.GAME_RULE, playersEditKeywords);
        GameRuleEvents.changeCallback(playersEditKeywords).register((value, server) ->
                server.getPlayerList().getPlayers().forEach(server.getCommands()::sendCommands));

        OpenSesame.init(this, configFile);

        ServerLifecycleEvents.SERVER_STARTED.register(OpenSesame::start);
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                OpenSesameCommand.register(dispatcher));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> OpenSesame.stop());
        ServerTickEvents.END_SERVER_TICK.register(server -> OpenSesame.tick());

        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer serverPlayer) || player.isSpectator()
                    || !player.getItemInHand(hand).is(Items.ECHO_SHARD)
                    || !(level.getBlockEntity(hit.getBlockPos()) instanceof SculkSensorBlockEntity sensor)) {
                return InteractionResult.PASS;
            }
            KeywordMenu.open(serverPlayer, sensor, null);
            return InteractionResult.SUCCESS;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && SensorKeywords.isUnbreakable(serverLevel, pos, state)) {
                player.sendOverlayMessage(Component.literal("This sculk sensor is unbreakable"));
                return false;
            }
            return true;
        });
    }

    @Override
    public Path gameDir() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public boolean isAdmin(CommandSourceStack source) {
        return OP.test(source);
    }

    @Override
    public boolean canEdit(CommandSourceStack source) {
        return OP.test(source) || (source.isPlayer() && source.getLevel().getGameRules().get(playersEditKeywords));
    }

    @Override
    public Predicate<CommandSourceStack> commandRequirement(Predicate<CommandSourceStack> check) {
        return PermissionPredicates.custom(context -> {
            CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
            return source != null && check.test(source);
        }, false);
    }
}
