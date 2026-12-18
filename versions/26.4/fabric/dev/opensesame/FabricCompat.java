package dev.opensesame;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.function.Predicate;

final class FabricCompat {

    static final Predicate<CommandSourceStack> OP = Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS);

    private FabricCompat() {
    }

    static Predicate<CommandSourceStack> requirement(Predicate<CommandSourceStack> check) {
        return PermissionPredicates.custom(context -> {
            CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
            return source != null && check.test(source);
        }, false);
    }
}
