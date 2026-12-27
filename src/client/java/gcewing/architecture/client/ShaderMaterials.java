package gcewing.architecture.client;

import gcewing.architecture.ArchitectureCraft;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.invoke.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.LoggerFactory;

/**
 * Optional Iris support. Shader packs recognize glowing blocks by their block ID, so luminous parts
 * of a shape are submitted with the ID of their material. Does nothing without Iris and Sodium.
 */
public final class ShaderMaterials {
  private record Access(MethodHandle settings, MethodHandle ids, MethodHandle begin) {}

  /** Only set while Sodium is building a block model on the current thread. */
  private static final ThreadLocal<Object> RENDERER = new ThreadLocal<>();

  private static final ThreadLocal<BlockState> CURRENT = new ThreadLocal<>();
  private static volatile Access access = find();

  private ShaderMaterials() {}

  private static Access find() {
    if (!FabricLoader.getInstance().isModLoaded("iris")) return null;
    try {
      var lookup = MethodHandles.publicLookup();
      Class<?> settings =
          Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
      Class<?> encoder =
          Class.forName(
              "net.irisshaders.iris.vertices.sodium.terrain.VertexEncoderInterface");
      return new Access(
          lookup.findStaticGetter(settings, "INSTANCE", settings),
          lookup.findVirtual(
              settings, "getBlockStateIds", MethodType.methodType(Object2IntMap.class)),
          lookup.findVirtual(
              encoder,
              "beginBlock",
              MethodType.methodType(
                  void.class, int.class, byte.class, byte.class, int.class, int.class, int.class)));
    } catch (ReflectiveOperationException | LinkageError e) {
      disabled(e);
      return null;
    }
  }

  private static void disabled(Throwable e) {
    LoggerFactory.getLogger(ArchitectureCraft.MOD_ID)
        .warn("Shader material IDs are unavailable with this Iris version", e);
  }

  public static void enter(Object renderer) {
    if (access != null) RENDERER.set(renderer);
  }

  public static void exit() {
    RENDERER.remove();
    CURRENT.remove();
  }

  static void use(BlockState material, BlockPos pos, int luminance) {
    if (RENDERER.get() == null || CURRENT.get() == material) return;
    begin(material, pos, luminance);
    CURRENT.set(material);
  }

  /** Return to the shape's own ID after a luminous material in the same block. */
  static void reset(BlockPos pos) {
    if (CURRENT.get() == null) return;
    begin(ArchitectureCraft.SHAPE.defaultBlockState(), pos, 0);
    CURRENT.remove();
  }

  private static void begin(BlockState state, BlockPos pos, int luminance) {
    Access iris = access;
    if (iris == null) return;
    try {
      var ids = (Object2IntMap<?>) iris.ids.invoke(iris.settings.invoke());
      if (ids == null) return; // No shader pack is active.
      iris.begin.invoke(
          RENDERER.get(),
          ids.getOrDefault(state, -1),
          (byte) 0,
          (byte) luminance,
          pos.getX(),
          pos.getY(),
          pos.getZ());
    } catch (Throwable e) {
      access = null;
      disabled(e);
    }
  }
}
