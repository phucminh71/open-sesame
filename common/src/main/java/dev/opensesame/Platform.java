package dev.opensesame;

import net.minecraft.commands.CommandSourceStack;

import java.nio.file.Path;
import java.util.function.Predicate;

public interface Platform {

    Path gameDir();

    boolean isAdmin(CommandSourceStack source);

    boolean canEdit(CommandSourceStack source);

    default Predicate<CommandSourceStack> commandRequirement(Predicate<CommandSourceStack> check) {
        return check;
    }
}
