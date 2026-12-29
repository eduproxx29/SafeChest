package com.eduproxx.safechest;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

public class SafeChest extends JavaPlugin implements Listener {

    private NamespacedKey itemKey;
    private NamespacedKey ownerKey;
    private NamespacedKey ownerNameKey;

    @Override
    public void onEnable() {
        itemKey = new NamespacedKey(this, "safe_chest_item");
        ownerKey = new NamespacedKey(this, "safe_owner_uuid");
        ownerNameKey = new NamespacedKey(this, "safe_owner_name");

        registerRecipe();
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("SafeChest 1.0 activado correctamente.");
    }

    private void registerRecipe() {
        ItemStack safeItem = createSafeItem();
        ShapedRecipe recipe = new ShapedRecipe(new NamespacedKey(this, "safe_chest_recipe"), safeItem);
        recipe.shape("III", "IBI", "III");
        recipe.setIngredient('I', Material.IRON_INGOT);
        recipe.setIngredient('B', Material.BARREL);
        Bukkit.addRecipe(recipe);
    }

    private ItemStack createSafeItem() {
        ItemStack item = new ItemStack(Material.BARREL);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "Caja Fuerte");
        meta.setLore(List.of(
                ChatColor.GRAY + "Solo el dueño puede abrirla o romperla.",
                ChatColor.AQUA + "Inmune a explosiones de TNT y Creepers."
        ));
        meta.getPersistentDataContainer().set(itemKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    // Al colocar la caja fuerte, se vincula al dueño
    @EventHandler
    public void onPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (!item.hasItemMeta()) return;
        PersistentDataContainer itemPdc = item.getItemMeta().getPersistentDataContainer();
        if (itemPdc.getOrDefault(itemKey, PersistentDataType.BYTE, (byte) 0) != 1) return;

        Block block = event.getBlockPlaced();
        if (block.getState() instanceof TileState state) {
            Player player = event.getPlayer();
            PersistentDataContainer pdc = state.getPersistentDataContainer();
            pdc.set(ownerKey, PersistentDataType.STRING, player.getUniqueId().toString());
            pdc.set(ownerNameKey, PersistentDataType.STRING, player.getName());
            state.update();

            player.playSound(block.getLocation(), Sound.BLOCK_IRON_DOOR_CLOSE, 1.0f, 0.8f);
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                    new TextComponent(ChatColor.GREEN + "¡Caja Fuerte vinculada a ti!"));
        }
    }

    // Solo el dueño (o un OP) puede abrirla
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.BARREL) return;
        if (!(block.getState() instanceof TileState state)) return;

        PersistentDataContainer pdc = state.getPersistentDataContainer();
        String ownerUuid = pdc.get(ownerKey, PersistentDataType.STRING);
        if (ownerUuid == null) return;

        Player player = event.getPlayer();
        if (!player.getUniqueId().toString().equals(ownerUuid) && !player.isOp()) {
            event.setCancelled(true);
            String ownerName = pdc.getOrDefault(ownerNameKey, PersistentDataType.STRING, "otro jugador");
            player.playSound(block.getLocation(), Sound.BLOCK_CHEST_LOCKED, 1.0f, 1.0f);
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                    new TextComponent(ChatColor.RED + "Esta Caja Fuerte pertenece a " + ownerName + "."));
        }
    }

    // Solo el dueño (o un OP) puede romperla; al romperla devuelve la Caja Fuerte
    @EventHandler
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.BARREL) return;
        if (!(block.getState() instanceof TileState state)) return;

        PersistentDataContainer pdc = state.getPersistentDataContainer();
        String ownerUuid = pdc.get(ownerKey, PersistentDataType.STRING);
        if (ownerUuid == null) return;

        Player player = event.getPlayer();
        if (!player.getUniqueId().toString().equals(ownerUuid) && !player.isOp()) {
            event.setCancelled(true);
            player.playSound(block.getLocation(), Sound.BLOCK_CHEST_LOCKED, 1.0f, 0.8f);
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR,
                    new TextComponent(ChatColor.RED + "No puedes romper la Caja Fuerte de otro jugador."));
            return;
        }

        // Si el dueño la rompe en supervivencia, suelta el ítem especial de Caja Fuerte
        if (player.getGameMode() != GameMode.CREATIVE) {
            event.setDropItems(false);
            block.getWorld().dropItemNaturally(block.getLocation(), createSafeItem());
        }
    }

    // Inmune a explosiones de entidades (TNT, Creeper, Happy Ghast, etc.)
    @EventHandler
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(this::isSafeChest);
    }

    // Inmune a explosiones de bloques (Camas, Anclas de reaparición)
    @EventHandler
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(this::isSafeChest);
    }

    private boolean isSafeChest(Block block) {
        if (block.getType() != Material.BARREL) return false;
        if (!(block.getState() instanceof TileState state)) return false;
        return state.getPersistentDataContainer().has(ownerKey, PersistentDataType.STRING);
    }
}
