package gcewing.architecture.client;

import gcewing.architecture.shape.Mesh;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.*;

/**
 * Continuous light for oblique and curved surfaces, which do not use the renderer's cube-face
 * smooth lighting. Without it each block has one flat light level and large slopes show steps.
 *
 * <p>Renderers combine a quad's own light with the block's light by taking the maximum. Every block
 * corner therefore uses the brightest cell around it, so the result is never below the block's own
 * light and blocks sharing a corner agree on its value.
 */
final class SurfaceLight {
  private final BlockAndTintGetter world;
  private final BlockPos pos;
  private final int[] cells = new int[27];
  private final boolean[] open = new boolean[27];
  private final float[] sky = new float[8], block = new float[8];
  private boolean sampled;

  SurfaceLight(BlockAndTintGetter world, BlockPos pos) {
    this.world = world;
    this.pos = pos;
  }

  /** Trilinear light at a position inside the block. */
  int at(Mesh.Vertex v) {
    if (!sampled) sample();
    double x = clamp(v.x()), y = clamp(v.y()), z = clamp(v.z());
    double s = 0, b = 0;
    for (int corner = 0; corner < 8; corner++) {
      double weight =
          ((corner & 1) != 0 ? x : 1 - x)
              * ((corner & 2) != 0 ? y : 1 - y)
              * ((corner & 4) != 0 ? z : 1 - z);
      s += weight * sky[corner];
      b += weight * block[corner];
    }
    return (int) Math.round(b * 16) | (int) Math.round(s * 16) << 16;
  }

  private static double clamp(double value) {
    return Math.max(0, Math.min(1, value));
  }

  private static int index(int x, int y, int z) {
    return (x + 1) * 9 + (y + 1) * 3 + z + 1;
  }

  private void sample() {
    sampled = true;
    var cursor = new BlockPos.MutableBlockPos();
    for (int x = -1; x <= 1; x++)
      for (int y = -1; y <= 1; y++)
        for (int z = -1; z <= 1; z++) {
          cursor.setWithOffset(pos, x, y, z);
          int i = index(x, y, z);
          open[i] = x == 0 && y == 0 && z == 0 || !world.getBlockState(cursor).isSolidRender();
          if (open[i])
            cells[i] =
                LightTexture.pack(
                    world.getBrightness(LightLayer.BLOCK, cursor),
                    world.getBrightness(LightLayer.SKY, cursor));
        }
    for (int corner = 0; corner < 8; corner++) sampleCorner(corner);
  }

  /** Only cells connected to this block around the corner count, so light cannot pass walls. */
  private void sampleCorner(int corner) {
    int sx = (corner & 1) != 0 ? 1 : -1,
        sy = (corner & 2) != 0 ? 1 : -1,
        sz = (corner & 4) != 0 ? 1 : -1;
    int reached = 1; // Bit n is the cell offset by the axes set in n.
    for (int step = 0; step < 7; step++)
      for (int cell = 1; cell < 8; cell++) {
        if ((reached & 1 << cell) != 0 || !open[cell(cell, sx, sy, sz)]) continue;
        if ((reached & (1 << (cell ^ 1) | 1 << (cell ^ 2) | 1 << (cell ^ 4))) != 0)
          reached |= 1 << cell;
      }
    for (int cell = 0; cell < 8; cell++) {
      if ((reached & 1 << cell) == 0) continue;
      int light = cells[cell(cell, sx, sy, sz)];
      block[corner] = Math.max(block[corner], LightTexture.block(light));
      sky[corner] = Math.max(sky[corner], LightTexture.sky(light));
    }
  }

  private static int cell(int bits, int sx, int sy, int sz) {
    return index(
        (bits & 1) != 0 ? sx : 0, (bits & 2) != 0 ? sy : 0, (bits & 4) != 0 ? sz : 0);
  }
}
