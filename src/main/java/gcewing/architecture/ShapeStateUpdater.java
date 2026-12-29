package gcewing.architecture;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Brings shapes saved by versions without light, sky cover or rain blocking up to date. */
final class ShapeStateUpdater {
  private static final Map<ServerLevel, List<ShapeBlockEntity>> PENDING = new WeakHashMap<>();
  private static final List<Heightmap.Types> TYPES =
      List.of(
          Heightmap.Types.MOTION_BLOCKING,
          Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
          Heightmap.Types.OCEAN_FLOOR);

  private ShapeStateUpdater() {}

  /** Saved heightmaps ignored shapes. Rain and outdoor checks read them, so add the shapes. */
  static void updateHeightmaps(LevelChunk chunk) {
    for (var entity : chunk.getBlockEntities().values()) {
      if (!(entity instanceof ShapeBlockEntity)) continue;
      var pos = entity.getBlockPos();
      for (var type : TYPES)
        chunk
            .getOrCreateHeightmapUnprimed(type)
            .update(pos.getX() & 15, pos.getY(), pos.getZ() & 15, entity.getBlockState());
    }
  }

  /**
   * Clients that receive a chunk between the state change and the light calculation would keep the
   * old light, since the server normally expects them to calculate block changes themselves.
   */
  private static void resendLight(ServerLevel level, Set<ChunkPos> changed) {
    var engine = level.getChunkSource().getLightEngine();
    CompletableFuture.allOf(
            changed.stream()
                .map(chunk -> engine.waitForPendingTasks(chunk.x, chunk.z))
                .toArray(CompletableFuture[]::new))
        .thenRunAsync(
            () -> {
              // Light reaches at most into the adjacent chunks.
              Set<ChunkPos> affected = new HashSet<>();
              for (ChunkPos chunk : changed)
                ChunkPos.rangeClosed(chunk, 1).forEach(affected::add);
              for (ChunkPos chunk : affected) {
                if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null) continue;
                var players = PlayerLookup.tracking(level, chunk);
                if (players.isEmpty()) continue;
                var packet = new ClientboundLightUpdatePacket(chunk, engine, null, null);
                for (var player : players) player.connection.send(packet);
              }
            },
            level.getServer());
  }

  static void register() {
    ServerChunkEvents.CHUNK_LOAD.register((level, chunk) -> updateHeightmaps(chunk));
    ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(
        (entity, level) -> {
          if (entity instanceof ShapeBlockEntity shape && shape.needsStateUpdate())
            PENDING.computeIfAbsent(level, k -> new ArrayList<>()).add(shape);
        });
    // Block states cannot be changed safely while their chunk is still being loaded.
    ServerTickEvents.END_WORLD_TICK.register(
        level -> {
          List<ShapeBlockEntity> shapes = PENDING.remove(level);
          if (shapes == null) return;
          Set<ChunkPos> changed = new HashSet<>();
          List<ShapeBlockEntity> waiting = new ArrayList<>();
          for (ShapeBlockEntity shape : shapes) {
            if (shape.isRemoved()) continue;
            var pos = shape.getBlockPos();
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null)
              waiting.add(shape);
            else {
              shape.updateState();
              changed.add(new ChunkPos(pos));
            }
          }
          if (!waiting.isEmpty()) PENDING.put(level, waiting);
          if (!changed.isEmpty()) resendLight(level, changed);
        });
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
  }
}
