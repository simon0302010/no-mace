package de.simon.nomace;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * No Mace: entfernt die Mace (Streitkolben) vollständig aus dem Spiel.
 *
 * <ul>
 *   <li>Rezept wird per Datapack-Override (Fabric Resource Condition) nie geladen.</li>
 *   <li>Spieler-Inventare, Cursor, offene Menüs und Endertruhen werden laufend bereinigt.</li>
 *   <li>Item-Entities, Rahmen, Mob-Ausrüstung, Container-Entities und Block-Entities
 *       (Kisten usw.) werden beim Laden und regelmäßig bereinigt – in allen Dimensionen.</li>
 *   <li>Angriffe/Benutzung mit einer Mace in der Hand werden blockiert.</li>
 * </ul>
 * Rein serverseitig: Clients brauchen die Mod nicht.
 */
public class NoMace implements ModInitializer {
	public static final String MOD_ID = "no-mace";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final ResourceKey<Recipe<?>> MACE_RECIPE =
			ResourceKey.create(Registries.RECIPE, Identifier.withDefaultNamespace("mace"));

	/** Wie oft (in Ticks) Endertruhen und alle Entities komplett geprüft werden. */
	private static final int FULL_SWEEP_INTERVAL = 20;

	private final Deque<PendingChunk> pendingChunks = new ArrayDeque<>();
	private long tickCounter = 0;

	private record PendingChunk(ServerLevel level, ChunkPos pos) {
	}

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTED.register(this::checkRecipe);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> checkRecipe(server));

		// Jedes Entity, das in irgendeine Dimension geladen/gespawnt wird
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> sanitizeEntity(entity));

		// Block-Entities (Kisten, Fässer, Trichter, Shulker, ...) beim Chunk-Laden;
		// verzögert auf das Tick-Ende, damit nichts während des Ladens verändert wird
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) ->
				pendingChunks.add(new PendingChunk(level, chunk.getPos())));

		ServerTickEvents.END_SERVER_TICK.register(this::onEndTick);

		// Letzte Verteidigungslinie: Mace in der Hand kann weder angreifen noch benutzt werden
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
				blockIfHoldingMace(player, level.isClientSide(), hand));
		UseItemCallback.EVENT.register((player, level, hand) ->
				blockIfHoldingMace(player, level.isClientSide(), hand));

		LOGGER.info("[No Mace] geladen – die Mace ist in allen Dimensionen deaktiviert.");
	}

	private InteractionResult blockIfHoldingMace(Player player, boolean clientSide, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (!MaceFilter.containsMace(held)) {
			return InteractionResult.PASS;
		}
		if (!clientSide) {
			player.setItemInHand(hand, MaceFilter.sanitize(held));
			player.containerMenu.broadcastChanges();
			LOGGER.info("[No Mace] Mace aus der Hand von {} entfernt.", player.getPlainTextName());
		}
		return InteractionResult.FAIL;
	}

	private void onEndTick(MinecraftServer server) {
		tickCounter++;
		boolean fullSweep = tickCounter % FULL_SWEEP_INTERVAL == 0;

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sanitizePlayer(player, fullSweep);
		}

		// Verzögerte Chunk-Prüfungen abarbeiten
		PendingChunk pending;
		while ((pending = pendingChunks.poll()) != null) {
			LevelChunk chunk = pending.level().getChunkSource().getChunkNow(pending.pos().x(), pending.pos().z());
			if (chunk != null) {
				sanitizeChunk(chunk);
			}
		}

		if (fullSweep) {
			for (ServerLevel level : server.getAllLevels()) {
				List<Entity> entities = new ArrayList<>();
				level.getAllEntities().forEach(entities::add);
				for (Entity entity : entities) {
					if (!(entity instanceof Player)) {
						sanitizeEntity(entity);
					}
				}
			}
		}
	}

	private void sanitizePlayer(ServerPlayer player, boolean includeEnderChest) {
		int removed = MaceFilter.sanitizeContainer(player.getInventory());

		AbstractContainerMenu menu = player.containerMenu;
		ItemStack carried = menu.getCarried();
		if (MaceFilter.containsMace(carried)) {
			menu.setCarried(MaceFilter.sanitize(carried));
			removed++;
		}
		// Offenes Menü (Kiste, Werkbank-Ergebnis, Amboss, Crafter, ...)
		for (Slot slot : menu.slots) {
			ItemStack stack = slot.getItem();
			if (MaceFilter.containsMace(stack)) {
				slot.set(MaceFilter.sanitize(stack));
				removed++;
			}
		}
		if (includeEnderChest) {
			removed += MaceFilter.sanitizeContainer(player.getEnderChestInventory());
		}
		if (removed > 0) {
			menu.broadcastChanges();
			player.inventoryMenu.broadcastChanges();
			LOGGER.info("[No Mace] {} Mace-Stack(s) bei {} entfernt.", removed, player.getPlainTextName());
		}
	}

	private void sanitizeEntity(Entity entity) {
		if (entity.isRemoved()) {
			return;
		}
		if (entity instanceof ItemEntity item) {
			ItemStack stack = item.getItem();
			if (MaceFilter.containsMace(stack)) {
				ItemStack clean = MaceFilter.sanitize(stack);
				if (clean.isEmpty()) {
					item.discard();
				} else {
					item.setItem(clean);
				}
			}
			return;
		}
		if (entity instanceof ItemFrame frame) {
			ItemStack stack = frame.getItem();
			if (MaceFilter.containsMace(stack)) {
				frame.setItem(MaceFilter.sanitize(stack));
			}
		}
		if (entity instanceof LivingEntity living && !(entity instanceof Player)) {
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				ItemStack stack = living.getItemBySlot(slot);
				if (MaceFilter.containsMace(stack)) {
					living.setItemSlot(slot, MaceFilter.sanitize(stack));
				}
			}
		}
		if (entity instanceof InventoryCarrier carrier) {
			MaceFilter.sanitizeContainer(carrier.getInventory());
		}
		if (entity instanceof Container container && !(entity instanceof Player)) {
			// Kisten-/Trichter-Loren, Kisten-Boote, ...
			MaceFilter.sanitizeContainer(container);
		}
	}

	private void sanitizeChunk(LevelChunk chunk) {
		for (BlockEntity blockEntity : List.copyOf(chunk.getBlockEntities().values())) {
			if (blockEntity instanceof Container container) {
				int removed = MaceFilter.sanitizeContainer(container);
				if (removed > 0) {
					LOGGER.info("[No Mace] {} Mace-Stack(s) aus Block-Entity bei {} entfernt.",
							removed, blockEntity.getBlockPos());
				}
			}
		}
	}

	private void checkRecipe(MinecraftServer server) {
		if (server.getRecipeManager().byKey(MACE_RECIPE).isPresent()) {
			LOGGER.warn("[No Mace] Das Mace-Rezept ist noch geladen! Ein anderes Datapack überschreibt es. "
					+ "Gecraftete Maces werden trotzdem sofort entfernt.");
		} else {
			LOGGER.info("[No Mace] Mace-Rezept ist deaktiviert.");
		}
	}
}
