package dev.opensesame;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.function.Predicate;

final class FabricCompat {

    static final Predicate<CommandSourceStack> OP = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);

    private FabricCompat() {
    }

    static Predicate<CommandSourceStack> requirement(Predicate<CommandSourceStack> check) {
        return check;
    }
}
