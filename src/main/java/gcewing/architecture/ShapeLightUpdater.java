package gcewing.architecture;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.server.level.ServerLevel;

/** Gives shapes saved before the light property existed the luminance of their materials. */
final class ShapeLightUpdater {
  private static final Map<ServerLevel, List<ShapeBlockEntity>> PENDING = new WeakHashMap<>();

  private ShapeLightUpdater() {}

  static void register() {
    ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register(
        (entity, level) -> {
          if (entity instanceof ShapeBlockEntity shape && shape.needsLightUpdate())
            PENDING.computeIfAbsent(level, k -> new ArrayList<>()).add(shape);
        });
    // Block states cannot be changed safely while their chunk is still being loaded.
    ServerTickEvents.END_WORLD_TICK.register(
        level -> {
          List<ShapeBlockEntity> shapes = PENDING.remove(level);
          if (shapes == null) return;
          List<ShapeBlockEntity> waiting = new ArrayList<>();
          for (ShapeBlockEntity shape : shapes) {
            if (shape.isRemoved()) continue;
            var pos = shape.getBlockPos();
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null)
              waiting.add(shape);
            else shape.updateLight();
          }
          if (!waiting.isEmpty()) PENDING.put(level, waiting);
        });
    ServerLifecycleEvents.SERVER_STOPPED.register(server -> PENDING.clear());
  }
}
