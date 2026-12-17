package dev.opensesame;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.CommonButtonData;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogAction;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.NumberRangeInput;
import net.minecraft.server.dialog.input.TextInput;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class KeywordMenu {

    private static final int WIDTH = 250;
    private static final int HALF_WIDTH = 150;

    private KeywordMenu() {
    }

    static void open(ServerPlayer player, SculkSensorBlockEntity sensor, Component status) {
        Map<String, Integer> keywords = SensorKeywords.get(sensor);
        List<DialogBody> body = new ArrayList<>();
        if (status != null)
            body.add(new PlainMessage(status, WIDTH));
        body.add(header(sensor));
        if (keywords.isEmpty())
            body.add(new PlainMessage(hint("No keywords: reacts to every vibration"), WIDTH));
        Component title = Component.literal("Sculk sensor keywords");

        if (!OpenSesameCommand.canEdit(player)) {
            keywords.forEach((keyword, strength) -> body.add(new PlainMessage(entry(keyword, strength), WIDTH)));
            show(player, new NoticeDialog(common(title, body, List.of(), DialogAction.CLOSE),
                    NoticeDialog.DEFAULT_ACTION));
            return;
        }
        int columns = keywords.size() > 4 ? 2 : 1;
        int width = columns == 2 ? HALF_WIDTH : WIDTH;
        List<ActionButton> buttons = new ArrayList<>();
        keywords.forEach((keyword, strength) -> buttons.add(button(entry(keyword, strength),
                Component.literal("Click to edit. Fires at strength " + strength + " (redstone and comparator)"),
                "edit", sensor, keyword, width)));
        buttons.add(button(Component.literal("+ Add keyword"), Component.literal("The sensor then fires only when "
                        + "someone nearby says one of its keywords, at that keyword's strength (1-15). "
                        + "Spaces and capitals don't matter."), "edit", sensor, "", width));
        if (OpenSesameCommand.isAdmin(player)) {
            boolean unbreakable = SensorKeywords.isUnbreakable(player.level(), sensor.getBlockPos(),
                    sensor.getBlockState());
            buttons.add(button(Component.literal("Unbreakable: " + (unbreakable ? "On" : "Off")),
                    Component.literal("Operators only. When on, no player, explosion or mob can break this sensor"),
                    "unbreakable", sensor, "", width));
        }
        ActionButton done = button("Done", "close", sensor, "", HALF_WIDTH);
        show(player, new MultiActionDialog(common(title, body, List.of(), DialogAction.NONE), buttons,
                Optional.of(done), columns));
    }

    private static DialogBody header(SculkSensorBlockEntity sensor) {
        boolean calibrated = sensor.getBlockState().is(Blocks.CALIBRATED_SCULK_SENSOR);
        String text = (calibrated ? "Calibrated sculk sensor" : "Sculk sensor")
                + " · hears " + sensor.getVibrationUser().getListenerRadius() + " blocks";
        return new ItemBody(new ItemStackTemplate(calibrated ? Items.CALIBRATED_SCULK_SENSOR : Items.SCULK_SENSOR),
                Optional.of(new PlainMessage(Component.literal(text), WIDTH - 30)), false, true, 16, 16);
    }

    private static Component entry(String keyword, int strength) {
        return Component.literal(keyword).append(hint(" · " + strength));
    }

    private static void openEditor(ServerPlayer player, SculkSensorBlockEntity sensor, String old, String text,
                                   int strength, Component error) {
        List<DialogBody> body = new ArrayList<>();
        if (error != null)
            body.add(new PlainMessage(error, WIDTH));
        body.add(new PlainMessage(hint("Spaces and capitals don't matter."), WIDTH));
        String note = old.isEmpty() ? "" : OpenSesameCommand.hearingNote(old).trim();
        if (!note.isEmpty())
            body.add(new PlainMessage(hint("\"" + old + "\" " + note), WIDTH));
        List<Input> inputs = List.of(
                new Input("keyword", new TextInput(WIDTH, Component.literal("Keyword"), true, text,
                        Math.max(64, text.length()), Optional.empty())),
                new Input("strength", new NumberRangeInput(WIDTH, Component.literal("Signal strength"),
                        "options.generic_value", new NumberRangeInput.RangeInfo(1, SensorKeywords.MAX_STRENGTH,
                        Optional.of((float) strength), Optional.of(1f)))));
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(button("Save", "save", sensor, old));
        if (!old.isEmpty())
            buttons.add(button("Remove", "remove", sensor, old));
        Component title = Component.literal(old.isEmpty() ? "Add keyword" : "Edit keyword");
        show(player, new MultiActionDialog(common(title, body, inputs, DialogAction.NONE), buttons,
                Optional.of(button("Back", "menu", sensor, old)), 2));
    }

    public static void handle(ServerPlayer player, Identifier id, Optional<Tag> payload) {
        if (!id.getNamespace().equals(OpenSesame.MOD_ID) || !(payload.orElse(null) instanceof CompoundTag tag))
            return;
        if (id.getPath().equals("close")) {
            player.connection.send(ClientboundClearDialogPacket.INSTANCE);
            return;
        }
        BlockPos pos = new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0));
        if (!player.isWithinBlockInteractionRange(pos, 1.0)
                || !(player.level().getBlockEntity(pos) instanceof SculkSensorBlockEntity sensor)) {
            player.connection.send(ClientboundClearDialogPacket.INSTANCE);
            return;
        }
        String old = OpenSesameConfig.normalize(tag.getStringOr("old", ""));
        if (!OpenSesameCommand.canEdit(player)) {
            open(player, sensor, error("You cannot edit keywords"));
            return;
        }
        switch (id.getPath()) {
            case "menu" -> open(player, sensor, null);
            case "edit" -> openEditor(player, sensor, old, old,
                    SensorKeywords.get(sensor).getOrDefault(old, SensorKeywords.MAX_STRENGTH), null);
            case "save" -> save(player, sensor, old, tag);
            case "remove" -> confirmRemove(player, sensor, old);
            case "remove_confirmed" -> {
                if (SensorKeywords.remove(sensor, old))
                    log(player, sensor, "removed \"" + old + "\"");
                open(player, sensor, success("Removed \"" + old + "\""));
            }
            case "unbreakable" -> {
                if (!OpenSesameCommand.isAdmin(player)) {
                    open(player, sensor, error("Only operators can make sensors unbreakable"));
                    return;
                }
                boolean unbreakable = !SensorKeywords.isUnbreakable(player.level(), pos, sensor.getBlockState());
                SensorKeywords.setUnbreakable(sensor, unbreakable);
                log(player, sensor, unbreakable ? "unbreakable" : "breakable");
                open(player, sensor, success(unbreakable ? "Now unbreakable" : "Can be broken again"));
            }
            default -> {
            }
        }
    }

    private static void save(ServerPlayer player, SculkSensorBlockEntity sensor, String old, CompoundTag tag) {
        String typed = tag.getStringOr("keyword", "");
        String keyword = OpenSesameConfig.normalize(typed);
        int strength = Math.clamp(Math.round(tag.getFloatOr("strength", SensorKeywords.MAX_STRENGTH)),
                1, SensorKeywords.MAX_STRENGTH);
        String problem = keyword.isEmpty() ? "Keyword must contain letters or digits"
                : OpenSesameCommand.vocabularyProblem(keyword);
        if (problem != null) {
            openEditor(player, sensor, old, typed, strength, error(problem));
            return;
        }
        if (!old.isEmpty() && !SensorKeywords.sameIgnoringSpaces(old, keyword))
            SensorKeywords.remove(sensor, old);
        SensorKeywords.add(sensor, keyword, strength);
        log(player, sensor, "\"" + keyword + "\" -> strength " + strength);
        open(player, sensor, success("Saved \"" + keyword + "\" · " + strength
                + OpenSesameCommand.hearingNote(keyword)));
    }

    private static void confirmRemove(ServerPlayer player, SculkSensorBlockEntity sensor, String old) {
        List<DialogBody> body = List.of(header(sensor));
        show(player, new ConfirmationDialog(
                common(Component.literal("Remove \"" + old + "\"?"), body, List.of(), DialogAction.NONE),
                button("Yes, remove", "remove_confirmed", sensor, old, HALF_WIDTH),
                button("No", "edit", sensor, old, HALF_WIDTH)));
    }

    private static CommonDialogData common(Component title, List<DialogBody> body, List<Input> inputs,
                                           DialogAction afterAction) {
        return new CommonDialogData(title, Optional.empty(), true, false, afterAction, body, inputs);
    }

    private static ActionButton button(String label, String action, SculkSensorBlockEntity sensor, String old) {
        return button(label, action, sensor, old, WIDTH);
    }

    private static ActionButton button(String label, String action, SculkSensorBlockEntity sensor, String old,
                                       int width) {
        return button(Component.literal(label), null, action, sensor, old, width);
    }

    private static ActionButton button(Component label, Component tooltip, String action,
                                       SculkSensorBlockEntity sensor, String old, int width) {
        CompoundTag tag = new CompoundTag();
        BlockPos pos = sensor.getBlockPos();
        tag.putInt("x", pos.getX());
        tag.putInt("y", pos.getY());
        tag.putInt("z", pos.getZ());
        tag.putString("old", old);
        return new ActionButton(new CommonButtonData(label, Optional.ofNullable(tooltip), width),
                Optional.of(new CustomAll(Identifier.fromNamespaceAndPath(OpenSesame.MOD_ID, action), Optional.of(tag))));
    }

    private static Component error(String text) {
        return Component.literal(text).withStyle(ChatFormatting.RED);
    }

    private static Component success(String text) {
        return Component.literal(text).withStyle(ChatFormatting.DARK_GREEN);
    }

    private static Component hint(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    private static void show(ServerPlayer player, Dialog dialog) {
        player.openDialog(Holder.direct(dialog));
    }

    private static void log(ServerPlayer player, SculkSensorBlockEntity sensor, String change) {
        OpenSesame.LOGGER.info("{} edited sensor at {}: {}", player.getName().getString(),
                sensor.getBlockPos().toShortString(), change);
    }
}
