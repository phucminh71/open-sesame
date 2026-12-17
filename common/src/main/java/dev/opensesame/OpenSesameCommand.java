package dev.opensesame;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

final class OpenSesameCommand {

    private static final double REACH = 20.0;
    private static final int LIST_RADIUS = 64;

    private static final Predicate<CommandSourceStack> OP = source -> OpenSesame.platform().isAdmin(source);
    private static final Predicate<CommandSourceStack> EDITOR = source -> OpenSesame.platform().canEdit(source);

    private OpenSesameCommand() {
    }

    static boolean canEdit(ServerPlayer player) {
        return EDITOR.test(player.createCommandSourceStack());
    }

    static boolean isAdmin(ServerPlayer player) {
        return OP.test(player.createCommandSourceStack());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(build());
    }

    public static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("opensesame")
                .requires(OpenSesame.platform().commandRequirement(EDITOR))
                .then(Commands.literal("add")
                        .then(Commands.argument("strength", IntegerArgument.integer(1, SensorKeywords.MAX_STRENGTH))
                                .then(Commands.argument("keyword", StringArgument.greedyString())
                                        .executes(context -> add(context,
                                                IntegerArgument.getInteger(context, "strength")))))
                        .then(Commands.argument("keyword", StringArgument.greedyString())
                                .executes(context -> add(context, SensorKeywords.MAX_STRENGTH))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("keyword", StringArgument.greedyString())
                                .executes(OpenSesameCommand::remove)))
                .then(Commands.literal("clear").executes(OpenSesameCommand::clear))
                .then(Commands.literal("unbreakable").requires(OpenSesame.platform().commandRequirement(OP))
                        .then(Commands.argument("unbreakable", BooleanArgument.bool())
                                .executes(OpenSesameCommand::unbreakable)))
                .then(Commands.literal("list").requires(OpenSesame.platform().commandRequirement(OP)).executes(OpenSesameCommand::list))
                .then(Commands.literal("reload").requires(OpenSesame.platform().commandRequirement(OP)).executes(OpenSesameCommand::reload));
    }

    private static int add(CommandContext<CommandSourceStack> context, int strength) throws CommandSyntaxException {
        String keyword = keyword(context);
        if (keyword == null)
            return 0;
        SculkSensorBlockEntity sensor = targetSensor(context);
        if (sensor == null)
            return 0;
        String problem = vocabularyProblem(keyword);
        if (problem != null) {
            context.getSource().sendFailure(Component.literal(problem));
            return 0;
        }
        SensorKeywords.add(sensor, keyword, strength);
        String message = "Sensor at " + sensor.getBlockPos().toShortString() + ": \"" + keyword + "\" -> strength "
                + strength + hearingNote(keyword);
        context.getSource().sendSuccess(() -> Component.literal(message), true);
        return 1;
    }

    private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        String keyword = keyword(context);
        if (keyword == null)
            return 0;
        SculkSensorBlockEntity sensor = targetSensor(context);
        if (sensor == null)
            return 0;
        if (!SensorKeywords.remove(sensor, keyword)) {
            context.getSource().sendFailure(Component.literal("That sensor has no keyword \"" + keyword + "\""));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal("Sensor at " + sensor.getBlockPos().toShortString()
                + ": removed \"" + keyword + "\""), true);
        return 1;
    }

    static String vocabularyProblem(String keyword) {
        SpeechEngine engine = engine();
        if (engine != null) {
            for (String word : keyword.split(" ")) {
                if (SpeechEngine.respell(word, engine::knows) == null)
                    return "Unknown word \"" + word + "\", try spelling it differently";
            }
        }
        return null;
    }

    static String hearingNote(String keyword) {
        SpeechEngine engine = engine();
        if (engine == null)
            return " (no speech model, not checked)";
        String spoken = engine.spoken(keyword);
        return spoken.equals(keyword) ? "" : " (listened for as \"" + spoken + "\")";
    }

    private static SpeechEngine engine() {
        VoiceManager voice = OpenSesame.voice();
        return voice == null ? null : voice.engine();
    }

    private static String keyword(CommandContext<CommandSourceStack> context) {
        String keyword = OpenSesameConfig.normalize(StringArgument.getString(context, "keyword"));
        if (keyword.isEmpty()) {
            context.getSource().sendFailure(Component.literal("Keyword must contain letters or digits"));
            return null;
        }
        return keyword;
    }

    private static int clear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        SculkSensorBlockEntity sensor = targetSensor(context);
        if (sensor == null)
            return 0;
        if (!SensorKeywords.clear(sensor)) {
            context.getSource().sendFailure(Component.literal("That sensor has no keywords"));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(
                "Sensor at " + sensor.getBlockPos().toShortString() + " is a normal sculk sensor again"), true);
        return 1;
    }

    private static int unbreakable(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        boolean unbreakable = BooleanArgument.getBool(context, "unbreakable");
        SculkSensorBlockEntity sensor = targetSensor(context);
        if (sensor == null)
            return 0;
        SensorKeywords.setUnbreakable(sensor, unbreakable);
        context.getSource().sendSuccess(() -> Component.literal("Sensor at " + sensor.getBlockPos().toShortString()
                + (unbreakable ? " is now unbreakable" : " can be broken again")), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        List<SensorKeywords.Bound> near = SensorKeywords.near(source.getLevel(), source.getPosition(), LIST_RADIUS);
        StringBuilder text = new StringBuilder(near.size() + " keyword sensor(s) within " + LIST_RADIUS + " blocks");
        near.forEach(bound -> text.append("\n").append(bound.sensor().getBlockPos().toShortString())
                .append(": ").append(describe(bound.keywords())));
        source.sendSuccess(() -> Component.literal(text.toString()), false);
        return near.size();
    }

    static String describe(Map<String, Integer> keywords) {
        StringBuilder text = new StringBuilder();
        keywords.forEach((keyword, strength) -> text.append(text.isEmpty() ? "" : ", ")
                .append('"').append(keyword).append("\" (").append(strength).append(')'));
        return text.toString();
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        OpenSesameConfig next = OpenSesameConfig.read(OpenSesame.configFile());
        if (next == null) {
            context.getSource().sendFailure(Component.literal("Invalid config.json, see log"));
            return 0;
        }
        OpenSesame.applyConfig(context.getSource().getServer(), next);
        context.getSource().sendSuccess(() -> Component.literal("Config reloaded"), true);
        return 1;
    }

    private static SculkSensorBlockEntity targetSensor(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        HitResult hit = player.pick(REACH, 1.0f, false);
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = ((BlockHitResult) hit).getBlockPos();
            if (player.level().getBlockEntity(pos) instanceof SculkSensorBlockEntity sensor)
                return sensor;
        }
        context.getSource().sendFailure(Component.literal("Look at a sculk sensor (within " + (int) REACH + " blocks)"));
        return null;
    }
}
