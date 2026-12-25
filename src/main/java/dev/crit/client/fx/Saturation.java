package dev.crit.client.fx;

import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import dev.crit.client.CritClient;
import dev.crit.client.modules.Modules;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Runs after the GUI, processing the completed frame without sampling the active attachment. */
public final class Saturation {
    private static GpuTexture scratch;
    private static GpuTextureView view;
    private static GpuBuffer settings;
    private static RenderPipeline pipeline, blit;
    private static GpuFormat format;
    private static int generation;
    private static boolean failed;
    private static final ByteBuffer PARAMETERS = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder());

    public static void apply(Minecraft mc) {
        if (failed || !mc.isGameLoadFinished() || !Modules.SATURATION.enabled() || Math.abs(Modules.SATURATION.strength() - 1) < 0.001) return;
        try {
            var target = mc.gameRenderer.mainRenderTarget();
            var source = target.getColorTexture();
            var sourceView = target.getColorTextureView();
            if (source == null || sourceView == null) return;
            var device = RenderSystem.getDevice();
            if (scratch == null || scratch.getWidth(0) != source.getWidth(0) || scratch.getHeight(0) != source.getHeight(0)
                    || scratch.getFormat() != source.getFormat()) {
                if (view != null) view.close();
                if (scratch != null) scratch.close();
                scratch = device.createTexture("Crit saturation frame", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                        source.getFormat(), source.getWidth(0), source.getHeight(0), 1, 1);
                view = device.createTextureView(scratch);
            }
            if (pipeline == null || format != source.getFormat()) {
                format = source.getFormat();
                int id = generation++;
                pipeline = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                        .withLocation(Identifier.fromNamespaceAndPath("critclient", "pipeline/saturation_" + id))
                        .withVertexShader("core/screenquad")
                        .withFragmentShader(Identifier.fromNamespaceAndPath("critclient", "core/saturation"))
                        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                        .withBindGroupLayout(BindGroupLayout.builder().withUniform("SaturationSettings", UniformType.UNIFORM_BUFFER).build())
                        .withColorTargetState(new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_ALL))
                        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build());
                blit = RenderPipelines.register(RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
                        .withLocation(Identifier.fromNamespaceAndPath("critclient", "pipeline/saturation_blit_" + id))
                        .withVertexShader("core/screenquad").withFragmentShader("core/blit_screen")
                        .withBindGroupLayout(BindGroupLayouts.IN_SAMPLER)
                        .withColorTargetState(new ColorTargetState(Optional.empty(), format, ColorTargetState.WRITE_ALL))
                        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).build());
            }
            if (settings == null) settings = device.createBuffer(() -> "Crit saturation settings", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);
            var encoder = device.createCommandEncoder();
            PARAMETERS.clear();
            PARAMETERS.putFloat((float) Modules.SATURATION.strength()).putFloat(0).putFloat(0).putFloat(0).flip();
            encoder.writeToBuffer(settings.slice(), PARAMETERS);
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            try (var pass = encoder.createRenderPass(() -> "Crit saturation", view, Optional.empty())) {
                pass.setPipeline(pipeline);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("SaturationSettings", settings);
                pass.bindTexture("InSampler", sourceView, sampler);
                pass.draw(3, 1, 0, 0);
            }
            try (var pass = encoder.createRenderPass(() -> "Crit saturation output", sourceView, Optional.empty())) {
                pass.setPipeline(blit);
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("InSampler", view, sampler);
                pass.draw(3, 1, 0, 0);
            }
        } catch (Exception e) {
            failed = true;
            CritClient.LOG.error("Saturation rendering failed; disabled for this session", e);
        }
    }

    public static void close() {
        if (view != null) view.close();
        if (scratch != null) scratch.close();
        if (settings != null) settings.close();
        view = null;
        scratch = null;
        settings = null;
    }

    private Saturation() {}
}
