package gcewing.architecture.client.mixin;

import gcewing.architecture.client.ShaderMaterials;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional: skipped when Sodium is absent or its renderer changes. */
@Pseudo
@Mixin(
    targets = "net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer",
    remap = false)
abstract class SodiumBlockRendererMixin {
  @Inject(method = "renderModel", at = @At("HEAD"), require = 0, remap = false)
  private void architecturecraft$enter(CallbackInfo ci) {
    ShaderMaterials.enter(this);
  }

  @Inject(method = "renderModel", at = @At("RETURN"), require = 0, remap = false)
  private void architecturecraft$exit(CallbackInfo ci) {
    ShaderMaterials.exit();
  }
}
