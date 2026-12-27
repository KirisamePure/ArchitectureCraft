package gcewing.architecture.shape;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Immutable geometry shared by world rendering, inventory rendering and collision generation. */
public record Mesh(List<Triangle> triangles, List<Box> boxes) {
  public record Vertex(
      double x, double y, double z, double u, double v, double nx, double ny, double nz) {
    private Vertex midpoint(Vertex o) {
      return new Vertex(
          (x + o.x) / 2,
          (y + o.y) / 2,
          (z + o.z) / 2,
          (u + o.u) / 2,
          (v + o.v) / 2,
          (nx + o.nx) / 2,
          (ny + o.ny) / 2,
          (nz + o.nz) / 2);
    }

    private double distanceSquared(Vertex o) {
      double dx = x - o.x, dy = y - o.y, dz = z - o.z;
      return dx * dx + dy * dy + dz * dz;
    }

    public Vertex transformed(Orientation o) {
      double[] p = o.point(x, y, z), n = o.vector(nx, ny, nz);
      return new Vertex(p[0], p[1], p[2], u, v, n[0], n[1], n[2]);
    }
  }

  public record Triangle(int material, Vertex a, Vertex b, Vertex c) {
    /**
     * Pieces whose bounds never span a whole block face. Sodium classifies quads by bounds alone and
     * assigns the four face-corner light values by vertex index when they span the face, which is
     * wrong for a triangle. Halving the longest edge once is always sufficient to avoid that path.
     */
    public List<Triangle> smoothLightingPieces() {
      if (!spansBlockFace(
          Math.min(a.x, Math.min(b.x, c.x)), Math.max(a.x, Math.max(b.x, c.x)),
          Math.min(a.y, Math.min(b.y, c.y)), Math.max(a.y, Math.max(b.y, c.y)),
          Math.min(a.z, Math.min(b.z, c.z)), Math.max(a.z, Math.max(b.z, c.z))))
        return List.of(this);
      double ab = a.distanceSquared(b), bc = b.distanceSquared(c), ca = c.distanceSquared(a);
      if (ab >= bc && ab >= ca) return split(a, b, c);
      return bc >= ca ? split(b, c, a) : split(c, a, b);
    }

    private List<Triangle> split(Vertex from, Vertex to, Vertex opposite) {
      Vertex middle = from.midpoint(to);
      return List.of(
          new Triangle(material, from, middle, opposite),
          new Triangle(material, middle, to, opposite));
    }

    private static boolean spansBlockFace(
        double x0, double x1, double y0, double y1, double z0, double z1) {
      int spanned = 0;
      if (x0 < 1e-3 && x1 > 1 - 1e-3) spanned++;
      if (y0 < 1e-3 && y1 > 1 - 1e-3) spanned++;
      if (z0 < 1e-3 && z1 > 1 - 1e-3) spanned++;
      return spanned >= 2;
    }
  }

  public record Box(double x0, double y0, double z0, double x1, double y1, double z1) {}

  private static final Map<String, Mesh> MODELS = new ConcurrentHashMap<>();

  public static Mesh model(String name) {
    return MODELS.computeIfAbsent(name, Mesh::read);
  }

  private static Mesh read(String name) {
    String path = "/assets/architecturecraft/models/" + name + ".objson";
    try (InputStream in = Mesh.class.getResourceAsStream(path)) {
      if (in == null) throw new IOException("Missing mesh " + path);
      JsonObject json =
          JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8))
              .getAsJsonObject();
      List<Triangle> triangles = new ArrayList<>();
      for (JsonElement element : json.getAsJsonArray("faces")) {
        JsonObject face = element.getAsJsonObject();
        List<Vertex> vertices = new ArrayList<>();
        for (JsonElement ve : face.getAsJsonArray("vertices")) {
          JsonArray v = ve.getAsJsonArray();
          vertices.add(
              new Vertex(
                  v.get(0).getAsDouble() + .5,
                  v.get(1).getAsDouble() + .5,
                  v.get(2).getAsDouble() + .5,
                  v.get(6).getAsDouble(),
                  v.get(7).getAsDouble(),
                  v.get(3).getAsDouble(),
                  v.get(4).getAsDouble(),
                  v.get(5).getAsDouble()));
        }
        for (JsonElement te : face.getAsJsonArray("triangles")) {
          JsonArray t = te.getAsJsonArray();
          triangles.add(
              new Triangle(
                  face.get("texture").getAsInt(),
                  vertices.get(t.get(0).getAsInt()),
                  vertices.get(t.get(1).getAsInt()),
                  vertices.get(t.get(2).getAsInt())));
        }
      }
      List<Box> boxes = new ArrayList<>();
      JsonArray bounds = json.has("boxes") ? json.getAsJsonArray("boxes") : new JsonArray();
      if (bounds.isEmpty() && json.has("bounds")) bounds.add(json.get("bounds"));
      for (JsonElement be : bounds) {
        JsonArray b = be.getAsJsonArray();
        boxes.add(
            new Box(
                b.get(0).getAsDouble() + .5,
                b.get(1).getAsDouble() + .5,
                b.get(2).getAsDouble() + .5,
                b.get(3).getAsDouble() + .5,
                b.get(4).getAsDouble() + .5,
                b.get(5).getAsDouble() + .5));
      }
      return new Mesh(List.copyOf(triangles), List.copyOf(boxes));
    } catch (IOException | RuntimeException e) {
      throw new IllegalStateException("Cannot load " + path, e);
    }
  }

  public Mesh transformed(Orientation o) {
    List<Triangle> ts =
        triangles.stream()
            .map(
                t ->
                    new Triangle(
                        t.material, t.a.transformed(o), t.b.transformed(o), t.c.transformed(o)))
            .toList();
    List<Box> bs = new ArrayList<>();
    for (Box b : boxes) {
      double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
      double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
      for (double x : new double[] {b.x0, b.x1})
        for (double y : new double[] {b.y0, b.y1})
          for (double z : new double[] {b.z0, b.z1}) {
            double[] p = o.point(x, y, z);
            for (int i = 0; i < 3; i++) {
              min[i] = Math.min(min[i], p[i]);
              max[i] = Math.max(max[i], p[i]);
            }
          }
      bs.add(new Box(min[0], min[1], min[2], max[0], max[1], max[2]));
    }
    return new Mesh(ts, List.copyOf(bs));
  }

  public static Mesh join(Collection<Mesh> meshes) {
    List<Triangle> ts = new ArrayList<>();
    List<Box> bs = new ArrayList<>();
    for (Mesh m : meshes) {
      ts.addAll(m.triangles);
      bs.addAll(m.boxes);
    }
    return new Mesh(List.copyOf(ts), List.copyOf(bs));
  }
}
