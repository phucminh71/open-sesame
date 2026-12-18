package dev.opensesame;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.Optional;

final class Compat {

    private Compat() {
    }

    static ArgumentType<Integer> integer(int min, int max) {
        return IntegerArgument.integer(min, max);
    }

    static int getInteger(CommandContext<?> context, String name) {
        return IntegerArgument.getInteger(context, name);
    }

    static ArgumentType<String> greedyString() {
        return StringArgument.greedyString();
    }

    static String getString(CommandContext<?> context, String name) {
        return StringArgument.getString(context, name);
    }

    static ArgumentType<Boolean> bool() {
        return BooleanArgument.bool();
    }

    static boolean getBool(CommandContext<?> context, String name) {
        return BooleanArgument.getBool(context, name);
    }

    static void overlay(Player player, Component message) {
        player.sendOverlayMessage(message);
    }

    static ItemBody itemBody(Item item, Optional<PlainMessage> description, boolean decorations, boolean tooltip,
                             int width, int height) {
        return new ItemBody(new ItemStackTemplate(item), description, decorations, tooltip, width, height);
    }
}
