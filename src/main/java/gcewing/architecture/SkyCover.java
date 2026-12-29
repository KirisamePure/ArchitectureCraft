package gcewing.architecture;

import gcewing.architecture.shape.Mesh;
import java.util.List;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The horizontal block face completely closed by opaque material, if any. The light engine only
 * sees the block state, so this has to be stored there. The value also hides covered neighbor
 * faces, hence it must describe a face that is really closed.
 */
public enum SkyCover implements StringRepresentable {
  NONE("none"),
  BOTTOM("bottom"),
  TOP("top");

  private final String name;

  SkyCover(String name) {
    this.name = name;
  }

  @Override
  public String getSerializedName() {
    return name;
  }

  static SkyCover of(ShapeData data, BlockState state) {
    if (!data.base().canOcclude() && !data.secondary().map(BlockState::canOcclude).orElse(false))
      return NONE;
    double bottom = 0, top = 0;
    // Faces of one mesh do not overlap, so their areas can be added.
    for (Mesh.Triangle t : ShapeGeometry.mesh(data, state, null, null).triangles()) {
      BlockState material = t.material() >= 2 ? data.secondary().orElse(data.base()) : data.base();
      if (!material.canOcclude()) continue;
      if (onFace(t, 0)) bottom += area(t);
      else if (onFace(t, 1)) top += area(t);
    }
    return bottom > 1 - 1e-6 ? BOTTOM : top > 1 - 1e-6 ? TOP : NONE;
  }

  private static boolean onFace(Mesh.Triangle t, double y) {
    for (var v : List.of(t.a(), t.b(), t.c()))
      if (Math.abs(v.y() - y) > 1e-6 || v.ny() * (y == 0 ? -1 : 1) < .999) return false;
    return true;
  }

  private static double area(Mesh.Triangle t) {
    return Math.abs(
            (t.b().x() - t.a().x()) * (t.c().z() - t.a().z())
                - (t.c().x() - t.a().x()) * (t.b().z() - t.a().z()))
        / 2;
  }
}
