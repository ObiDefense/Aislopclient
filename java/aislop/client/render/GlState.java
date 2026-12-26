package aislop.client.render;

import static org.lwjgl.opengl.GL33C.*;

import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryStack;

/**
 * Snapshot of every piece of GL state {@link Renderer} touches. The game caches GL state on its
 * side, so anything left different here would show up as broken rendering later.
 */
public final class GlState {
    private static final int[] CAPS = {
        GL_BLEND, GL_DEPTH_TEST, GL_CULL_FACE, GL_SCISSOR_TEST, GL_STENCIL_TEST, GL_COLOR_LOGIC_OP, GL_FRAMEBUFFER_SRGB
    };
    private static final int[] UNPACK = {
        GL_UNPACK_ALIGNMENT, GL_UNPACK_ROW_LENGTH, GL_UNPACK_SKIP_ROWS, GL_UNPACK_SKIP_PIXELS
    };

    private final boolean[] caps = new boolean[CAPS.length];
    private final int[] unpack = new int[UNPACK.length];
    private final int drawFramebuffer = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
    private final int program = glGetInteger(GL_CURRENT_PROGRAM);
    private final int vertexArray = glGetInteger(GL_VERTEX_ARRAY_BINDING);
    private final int arrayBuffer = glGetInteger(GL_ARRAY_BUFFER_BINDING);
    private final int unpackBuffer = glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
    private final int activeTexture = glGetInteger(GL_ACTIVE_TEXTURE);
    private final int texture;
    private final int sampler;
    private final int blendSrcRgb = glGetInteger(GL_BLEND_SRC_RGB);
    private final int blendDstRgb = glGetInteger(GL_BLEND_DST_RGB);
    private final int blendSrcAlpha = glGetInteger(GL_BLEND_SRC_ALPHA);
    private final int blendDstAlpha = glGetInteger(GL_BLEND_DST_ALPHA);
    private final int blendEquationRgb = glGetInteger(GL_BLEND_EQUATION_RGB);
    private final int blendEquationAlpha = glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final int polygonMode;
    private final int[] viewport = new int[4];
    private final int[] scissor = new int[4];
    private final boolean[] colorMask = new boolean[4];

    private GlState() {
        for (int i = 0; i < CAPS.length; i++) caps[i] = glIsEnabled(CAPS[i]);
        for (int i = 0; i < UNPACK.length; i++) unpack[i] = glGetInteger(UNPACK[i]);
        glGetIntegerv(GL_VIEWPORT, viewport);
        glGetIntegerv(GL_SCISSOR_BOX, scissor);
        int[] modes = new int[2];
        glGetIntegerv(GL_POLYGON_MODE, modes);
        polygonMode = modes[0];
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer mask = stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK, mask);
            for (int i = 0; i < 4; i++) colorMask[i] = mask.get(i) != 0;
        }
        glActiveTexture(GL_TEXTURE0);
        texture = glGetInteger(GL_TEXTURE_BINDING_2D);
        sampler = glGetInteger(GL_SAMPLER_BINDING);
        glActiveTexture(activeTexture);
    }

    public static GlState save() {
        return new GlState();
    }

    public void restore() {
        for (int i = 0; i < CAPS.length; i++) {
            if (caps[i]) glEnable(CAPS[i]);
            else glDisable(CAPS[i]);
        }
        glBindBuffer(GL_PIXEL_UNPACK_BUFFER, unpackBuffer);
        for (int i = 0; i < UNPACK.length; i++) glPixelStorei(UNPACK[i], unpack[i]);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, drawFramebuffer);
        glUseProgram(program);
        glBindVertexArray(vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, arrayBuffer);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, texture);
        glBindSampler(0, sampler);
        glActiveTexture(activeTexture);
        glBlendFuncSeparate(blendSrcRgb, blendDstRgb, blendSrcAlpha, blendDstAlpha);
        glBlendEquationSeparate(blendEquationRgb, blendEquationAlpha);
        glPolygonMode(GL_FRONT_AND_BACK, polygonMode);
        glViewport(viewport[0], viewport[1], viewport[2], viewport[3]);
        glScissor(scissor[0], scissor[1], scissor[2], scissor[3]);
        glColorMask(colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
    }
}
