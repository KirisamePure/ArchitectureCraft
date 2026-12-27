package gcewing.architecture.client;

import gcewing.architecture.*;
import gcewing.architecture.shape.*;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;

/** Large slopes must not show one flat light level per block. */
final class SurfaceLightRegression {
  private static final BlockPos START = new BlockPos(24, 5, 30);
  private static final int LENGTH = 8;

  static void setup(ServerLevel level) {
    // A canopy makes sky light fall off along the row.
    for (int x = -2; x < LENGTH + 6; x++)
      for (int z = -6; z <= 6; z++)
        level.setBlockAndUpdate(START.offset(x, 2, z), Blocks.STONE.defaultBlockState());
    for (int x = 0; x < LENGTH; x++) {
      level.setBlockAndUpdate(START.east(x), ArchitectureCraft.SHAPE.defaultBlockState());
      ((ShapeBlockEntity) level.getBlockEntity(START.east(x)))
          .setData(
              new ShapeData(
                  Shape.RoofTile.id, Blocks.STONE.defaultBlockState(), Optional.empty(), 0, 0));
    }
  }

  static void verify(Minecraft mc) {
    int steps = 0;
    for (int x = 0; x + 1 < LENGTH; x++) {
      BlockPos pos = START.east(x), next = pos.east();
      var here = new SurfaceLight(mc.level, pos);
      var there = new SurfaceLight(mc.level, next);
      int sky = mc.level.getBrightness(LightLayer.SKY, pos);
      if (sky != mc.level.getBrightness(LightLayer.SKY, next)) steps++;
      for (int y = 0; y <= 1; y++)
        for (int z = 0; z <= 1; z++) {
          int light = here.at(vertex(1, y, z));
          if (light != there.at(vertex(0, y, z)))
            throw new AssertionError("Light is discontinuous between adjacent slopes at " + pos);
          if (light >>> 16 < sky * 16)
            throw new AssertionError("Surface light is below the block's own light at " + pos);
        }
    }
    if (steps == 0) throw new AssertionError("Regression must cover differing light levels");
  }

  private static Mesh.Vertex vertex(double x, double y, double z) {
    return new Mesh.Vertex(x, y, z, 0, 0, 0, 1, 0);
  }
}
