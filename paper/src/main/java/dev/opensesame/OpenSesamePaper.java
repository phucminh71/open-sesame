package dev.opensesame;

import com.mojang.brigadier.tree.LiteralCommandNode;
import de.maxhenkel.voicechat.api.BukkitVoicechatService;
import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.SculkSensorBlockEntity;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftServer;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockReceiveGameEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
import java.util.Optional;

public final class OpenSesamePaper extends JavaPlugin implements Platform, Listener {

    @Override
    public void onEnable() {
        Path gameDir = gameDir();
        OpenSesameConfig.defaultModelPath =
                gameDir.relativize(getDataFolder().toPath().toAbsolutePath().resolve("models")).toString().replace('\\', '/');
        OpenSesame.init(this, getDataFolder().toPath().resolve("config.json"));

        BukkitVoicechatService voicechat = getServer().getServicesManager().load(BukkitVoicechatService.class);
        if (voicechat == null) {
            getSLF4JLogger().error("Simple Voice Chat missing, disabling");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        voicechat.registerPlugin(new OpenSesamePlugin());

        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(paperNode(OpenSesameCommand.build().build())));

        MinecraftServer server = ((CraftServer) getServer()).getServer();
        getServer().getScheduler().runTask(this, () -> OpenSesame.start(server));
        getServer().getScheduler().runTaskTimer(this, OpenSesame::tick, 1, 1);
    }

    @Override
    public void onDisable() {
        OpenSesame.stop();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static LiteralCommandNode<io.papermc.paper.command.brigadier.CommandSourceStack> paperNode(
            LiteralCommandNode<CommandSourceStack> node) {
        return (LiteralCommandNode) node;
    }

    @Override
    public Path gameDir() {
        return Path.of("").toAbsolutePath();
    }

    @Override
    public boolean isAdmin(CommandSourceStack source) {
        return source.getBukkitSender().hasPermission("opensesame.admin");
    }

    @Override
    public boolean canEdit(CommandSourceStack source) {
        return source.getBukkitSender().hasPermission("opensesame.edit");
    }


    @EventHandler(ignoreCancelled = true)
    public void onReceiveGameEvent(BlockReceiveGameEvent event) {
        Block block = event.getBlock();
        if (SensorKeywords.isBound(level(block), pos(block)))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityStep(EntityInteractEvent event) {
        Block block = event.getBlock();
        if (SensorKeywords.isBound(level(block), pos(block)))
            event.setCancelled(true);
    }


    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (event.getAction() == Action.PHYSICAL && block != null && SensorKeywords.isBound(level(block), pos(block))) {
            event.setCancelled(true);
            return;
        }
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || block == null || event.getItem() == null
                || event.getItem().getType() != Material.ECHO_SHARD
                || !(level(block).getBlockEntity(pos(block)) instanceof SculkSensorBlockEntity sensor)) {
            return;
        }
        event.setCancelled(true);
        KeywordMenu.open(((CraftPlayer) event.getPlayer()).getHandle(), sensor, null);
    }

    @EventHandler
    public void onCustomClick(PlayerCustomClickEvent event) {
        if (!event.getIdentifier().namespace().equals(OpenSesame.MOD_ID)
                || !(event.getCommonConnection() instanceof PlayerGameConnection connection)) {
            return;
        }
        BinaryTagHolder tag = event.getTag();
        if (tag == null)
            return;
        try {
            KeywordMenu.handle(((CraftPlayer) connection.getPlayer()).getHandle(),
                    Identifier.fromNamespaceAndPath(OpenSesame.MOD_ID, event.getIdentifier().value()),
                    Optional.of(TagParser.parseCompoundFully(tag.string())));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
        }
    }


    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (unbreakable(event.getBlock())) {
            event.setCancelled(true);
            ((CraftPlayer) event.getPlayer()).getHandle()
                    .sendOverlayMessage(Component.literal("This sculk sensor is unbreakable"));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(OpenSesamePaper::unbreakable);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(OpenSesamePaper::unbreakable);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChangeBlock(EntityChangeBlockEvent event) {
        if (unbreakable(event.getBlock()))
            event.setCancelled(true);
    }

    private static boolean unbreakable(Block block) {
        ServerLevel level = level(block);
        BlockPos pos = pos(block);
        return SensorKeywords.isUnbreakable(level, pos, level.getBlockState(pos));
    }

    private static ServerLevel level(Block block) {
        return ((CraftWorld) block.getWorld()).getHandle();
    }

    private static BlockPos pos(Block block) {
        return new BlockPos(block.getX(), block.getY(), block.getZ());
    }
}
