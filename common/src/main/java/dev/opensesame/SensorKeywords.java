package dev.opensesame;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class SensorKeywords {

    static final int MAX_STRENGTH = 15;
    private static final String KEYWORDS = "keywords";
    private static final String UNBREAKABLE = "unbreakable";
    private static final CompoundTag HAS_KEYWORDS = new CompoundTag();
    private static final CompoundTag IS_UNBREAKABLE = new CompoundTag();

    static {
        CompoundTag keywords = new CompoundTag();
        keywords.put(KEYWORDS, new CompoundTag());
        HAS_KEYWORDS.put(OpenSesame.MOD_ID, keywords);
        CompoundTag unbreakable = new CompoundTag();
        unbreakable.putBoolean(UNBREAKABLE, true);
        IS_UNBREAKABLE.put(OpenSesame.MOD_ID, unbreakable);
    }

    private SensorKeywords() {
    }

    record Bound(SculkSensorBlockEntity sensor, Map<String, Integer> keywords) {
    }

    public static boolean isBound(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof SculkSensorBlockEntity sensor && matches(sensor, HAS_KEYWORDS);
    }

    private static boolean matches(BlockEntity sensor, CompoundTag probe) {
        CustomData data = sensor.components().get(DataComponents.CUSTOM_DATA);
        return data != null && data.matchedBy(probe);
    }

    static Map<String, Integer> get(BlockEntity sensor) {
        Map<String, Integer> keywords = new TreeMap<>();
        CompoundTag stored = keywordsTag(customTag(sensor));
        for (String key : stored.keySet()) {
            String keyword = OpenSesameConfig.normalize(key);
            if (!keyword.isEmpty())
                keywords.put(keyword, Math.clamp(stored.getIntOr(key, MAX_STRENGTH), 1, MAX_STRENGTH));
        }
        return keywords;
    }

    static void add(SculkSensorBlockEntity sensor, String keyword, int strength) {
        CompoundTag tag = customTag(sensor);
        CompoundTag ours = tag.getCompoundOrEmpty(OpenSesame.MOD_ID);
        CompoundTag keywords = keywordsTag(tag);
        keywords.keySet().removeIf(key -> sameIgnoringSpaces(key, keyword));
        keywords.putInt(keyword, strength);
        ours.put(KEYWORDS, keywords);
        tag.put(OpenSesame.MOD_ID, ours);
        store(sensor, tag);
    }

    static boolean remove(SculkSensorBlockEntity sensor, String keyword) {
        CompoundTag tag = customTag(sensor);
        CompoundTag keywords = keywordsTag(tag);
        String stored = keywords.keySet().stream()
                .filter(key -> sameIgnoringSpaces(key, keyword)).findFirst().orElse(null);
        if (stored == null)
            return false;
        keywords.remove(stored);
        if (keywords.isEmpty())
            removeOurs(tag, KEYWORDS);
        store(sensor, tag);
        return true;
    }

    static boolean clear(SculkSensorBlockEntity sensor) {
        if (get(sensor).isEmpty())
            return false;
        CompoundTag tag = customTag(sensor);
        removeOurs(tag, KEYWORDS);
        store(sensor, tag);
        return true;
    }

    public static boolean isUnbreakable(ServerLevel level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof SculkSensorBlock && level.getBlockEntity(pos) instanceof SculkSensorBlockEntity
                sensor && matches(sensor, IS_UNBREAKABLE);
    }

    static void setUnbreakable(SculkSensorBlockEntity sensor, boolean unbreakable) {
        CompoundTag tag = customTag(sensor);
        if (unbreakable) {
            CompoundTag ours = tag.getCompoundOrEmpty(OpenSesame.MOD_ID);
            ours.putBoolean(UNBREAKABLE, true);
            tag.put(OpenSesame.MOD_ID, ours);
        } else
            removeOurs(tag, UNBREAKABLE);
        store(sensor, tag);
    }

    private static void removeOurs(CompoundTag customTag, String key) {
        CompoundTag ours = customTag.getCompoundOrEmpty(OpenSesame.MOD_ID);
        ours.remove(key);
        if (ours.isEmpty())
            customTag.remove(OpenSesame.MOD_ID);
    }

    static boolean sameIgnoringSpaces(String storedKey, String keyword) {
        return OpenSesameConfig.normalize(storedKey).replace(" ", "").equals(keyword.replace(" ", ""));
    }

    private static CompoundTag keywordsTag(CompoundTag customTag) {
        return customTag.getCompoundOrEmpty(OpenSesame.MOD_ID).getCompoundOrEmpty(KEYWORDS);
    }

    private static CompoundTag customTag(BlockEntity sensor) {
        CustomData data = sensor.components().get(DataComponents.CUSTOM_DATA);
        return data == null ? new CompoundTag() : data.copyTag();
    }

    private static void store(BlockEntity sensor, CompoundTag tag) {
        sensor.setComponents(DataComponentMap.builder()
                .addAll(sensor.components())
                .set(DataComponents.CUSTOM_DATA, tag.isEmpty() ? null : CustomData.of(tag))
                .build());
        sensor.setChanged();
    }

    static List<Bound> near(ServerLevel level, Vec3 center, int radius) {
        List<Bound> found = new ArrayList<>();
        int minX = Mth.floor(center.x - radius) >> 4;
        int maxX = Mth.floor(center.x + radius) >> 4;
        int minZ = Mth.floor(center.z - radius) >> 4;
        int maxZ = Mth.floor(center.z + radius) >> 4;
        double radiusSqr = (double) radius * radius;
        for (int chunkX = minX; chunkX <= maxX; chunkX++) {
            for (int chunkZ = minZ; chunkZ <= maxZ; chunkZ++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
                if (chunk == null)
                    continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (blockEntity instanceof SculkSensorBlockEntity sensor && !sensor.isRemoved()
                            && sensor.getBlockPos().distToCenterSqr(center) <= radiusSqr && matches(sensor, HAS_KEYWORDS)) {
                        Map<String, Integer> keywords = get(sensor);
                        if (!keywords.isEmpty())
                            found.add(new Bound(sensor, keywords));
                    }
                }
            }
        }
        return found;
    }

    static Set<String> keywordsNear(ServerPlayer player) {
        Set<String> keywords = new HashSet<>();
        for (Bound bound : near(player.level(), player.position(), 16))
            keywords.addAll(bound.keywords().keySet());
        return keywords;
    }

    static void trigger(ServerPlayer player, String text, double db, VoiceManager manager) {
        ServerLevel level = player.level();
        int voiceRadius = OpenSesame.radius(db);
        List<Bound> candidates = near(level, player.position(), voiceRadius);
        Set<String> keywords = new HashSet<>();
        candidates.forEach(bound -> keywords.addAll(bound.keywords().keySet()));
        Set<String> heard = new PhraseMatcher(keywords).match(text);
        for (Bound bound : candidates) {
            String said = null;
            int strength = 0;
            for (Map.Entry<String, Integer> entry : bound.keywords().entrySet()) {
                if (heard.contains(entry.getKey()) && entry.getValue() > strength) {
                    said = entry.getKey();
                    strength = entry.getValue();
                }
            }
            if (said == null)
                continue;
            SculkSensorBlockEntity sensor = bound.sensor();
            BlockPos pos = sensor.getBlockPos();
            BlockState state = sensor.getBlockState();
            if (!(state.getBlock() instanceof SculkSensorBlock block))
                continue;
            int listenerRadius = sensor.getVibrationUser().getListenerRadius();
            float distance = (float) Math.sqrt(pos.distToCenterSqr(player.position()));
            if (distance > listenerRadius || !SculkSensorBlock.canActivate(state))
                continue;
            sensor.setLastVibrationFrequency(strength);
            block.activate(player, level, pos, state, strength, strength);
            manager.debug("Keyword \"{}\" from {} ({} dB, reach {}, {} blocks) fired sensor at {} with strength {}",
                    said, player.getName().getString(), Math.round(db), voiceRadius, Math.round(distance),
                    pos.toShortString(), strength);
        }
    }
}
