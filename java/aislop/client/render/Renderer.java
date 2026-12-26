package aislop.client.render;

import static org.lwjgl.opengl.GL33C.*;

import aislop.client.gui.ClickGui;
import java.nio.FloatBuffer;
import org.lwjgl.system.MemoryUtil;

/**
 * Batched 2D drawing: rounded rectangles, shadows and text. Coordinates are GUI units with the
 * origin at the top left; {@link #width()} and {@link #height()} give the screen size in them.
 */
public final class Renderer {
    private static final int FLOATS = 12, MAX_VERTICES = 6 * 2048;

    private static final String VERTEX = """
            #version 330 core
            layout(location = 0) in vec2 position;
            layout(location = 1) in vec2 local;
            layout(location = 2) in vec4 color;
            layout(location = 3) in vec4 shape;
            uniform vec2 screen;
            out vec2 vLocal;
            out vec4 vColor;
            flat out vec4 vShape;
            void main() {
                gl_Position = vec4(position.x / screen.x * 2.0 - 1.0, 1.0 - position.y / screen.y * 2.0, 0.0, 1.0);
                vLocal = local;
                vColor = color;
                vShape = shape;
            }
            """;
    // shape = half width, half height, corner radius, edge softness; a negative half width means text.
    private static final String FRAGMENT = """
            #version 330 core
            in vec2 vLocal;
            in vec4 vColor;
            flat in vec4 vShape;
            uniform sampler2D atlas;
            out vec4 result;
            void main() {
                float coverage;
                if (vShape.x < 0.0) {
                    coverage = texture(atlas, vLocal).r;
                } else {
                    vec2 q = abs(vLocal) - vShape.xy + vShape.z;
                    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - vShape.z;
                    coverage = 1.0 - smoothstep(-vShape.w, vShape.w, d);
                }
                result = vec4(vColor.rgb, vColor.a * coverage);
            }
            """;

    private final int program, vertexArray, vertexBuffer, screenUniform;
    private final FloatBuffer vertices = MemoryUtil.memAllocFloat(MAX_VERTICES * FLOATS);
    private FontAtlas font;
    private int pixelWidth, pixelHeight;
    private float scale;
    private float alpha = 1;

    public Renderer() {
        program = glCreateProgram();
        int vertex = compile(GL_VERTEX_SHADER, VERTEX), fragment = compile(GL_FRAGMENT_SHADER, FRAGMENT);
        glAttachShader(program, vertex);
        glAttachShader(program, fragment);
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) {
            throw new IllegalStateException("shader link failed: " + glGetProgramInfoLog(program));
        }
        glDeleteShader(vertex);
        glDeleteShader(fragment);
        screenUniform = glGetUniformLocation(program, "screen");
        glUseProgram(program);
        glUniform1i(glGetUniformLocation(program, "atlas"), 0);

        vertexArray = glGenVertexArrays();
        vertexBuffer = glGenBuffers();
        glBindVertexArray(vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
        int[] sizes = {2, 2, 4, 4};
        for (int i = 0, offset = 0; i < sizes.length; offset += sizes[i++]) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, sizes[i], GL_FLOAT, false, FLOATS * Float.BYTES, (long) offset * Float.BYTES);
        }
    }

    private static int compile(int type, String source) {
        int shader = glCreateShader(type);
        glShaderSource(shader, source);
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) {
            throw new IllegalStateException("shader compile failed: " + glGetShaderInfoLog(shader));
        }
        return shader;
    }

    public void begin(int framebufferWidth, int framebufferHeight, float contentScale) {
        pixelWidth = framebufferWidth;
        pixelHeight = framebufferHeight;

        glActiveTexture(GL_TEXTURE0);
        // Shrink on small windows so the ClickGUI fits. Steps of 1/8 keep a window being resized
        // from rebuilding the font every frame.
        float wanted = Math.min(contentScale, Math.min(pixelWidth / ClickGui.MIN_SCREEN_WIDTH, pixelHeight / ClickGui.MIN_SCREEN_HEIGHT));
        wanted = Math.max(0.5f, (float) Math.floor(wanted * 8) / 8);
        if (font == null || wanted != scale) {
            if (font != null) font.delete();
            scale = wanted;
            font = new FontAtlas(scale);
        }

        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        glViewport(0, 0, pixelWidth, pixelHeight);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_SCISSOR_TEST);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_COLOR_LOGIC_OP);
        glDisable(GL_FRAMEBUFFER_SRGB);
        glEnable(GL_BLEND);
        glBlendEquation(GL_FUNC_ADD);
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
        glColorMask(true, true, true, true);
        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        glUseProgram(program);
        glUniform2f(screenUniform, pixelWidth, pixelHeight);
        glBindVertexArray(vertexArray);
        glBindBuffer(GL_ARRAY_BUFFER, vertexBuffer);
        glBindTexture(GL_TEXTURE_2D, font.texture);
        glBindSampler(0, 0);
    }

    public void end() {
        flush();
    }

    private void flush() {
        if (vertices.position() == 0) return;
        vertices.flip();
        glBufferData(GL_ARRAY_BUFFER, vertices, GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, vertices.limit() / FLOATS);
        vertices.clear();
    }

    public float width() {
        return pixelWidth / scale;
    }

    public float height() {
        return pixelHeight / scale;
    }

    /** Framebuffer pixels per GUI unit. */
    public float scale() {
        return scale;
    }

    /** Multiplies the opacity of everything drawn afterwards. */
    public void setAlpha(float alpha) {
        this.alpha = alpha;
    }

    public void rect(float x, float y, float w, float h, float radius, int argb) {
        shape(x, y, w, h, radius, 0.5f, argb);
    }

    public void shadow(float x, float y, float w, float h, float radius, float blur, int argb) {
        shape(x, y, w, h, radius, blur * scale, argb);
    }

    private void shape(float x, float y, float w, float h, float radius, float soft, int argb) {
        float halfW = w * scale / 2, halfH = h * scale / 2;
        float centerX = x * scale + halfW, centerY = y * scale + halfH;
        float outW = halfW + soft + 0.5f, outH = halfH + soft + 0.5f;
        quad(centerX - outW, centerY - outH, centerX + outW, centerY + outH,
                -outW, -outH, outW, outH, argb, halfW, halfH, Math.min(radius * scale, Math.min(halfW, halfH)), soft);
    }

    /** Draws one line of text, vertically centred on {@code centerY}. */
    public void text(TextStyle style, String text, float x, float centerY, int argb) {
        float[] glyphs = font.glyphs(style);
        float penX = Math.round(x * scale);
        float penY = Math.round(centerY * scale + font.baseline(style));
        for (int i = 0; i < text.length(); i++) {
            int g = FontAtlas.offset(text.charAt(i));
            float left = Math.round(penX + glyphs[g + 4]), top = penY + glyphs[g + 5];
            quad(left, top, left + glyphs[g + 6] - glyphs[g + 4], penY + glyphs[g + 7],
                    glyphs[g], glyphs[g + 1], glyphs[g + 2], glyphs[g + 3], argb, -1, 0, 0, 0);
            penX += glyphs[g + 8];
        }
    }

    public float textWidth(TextStyle style, String text) {
        float[] glyphs = font.glyphs(style);
        float width = 0;
        for (int i = 0; i < text.length(); i++) width += glyphs[FontAtlas.offset(text.charAt(i)) + 8];
        return width / scale;
    }

    private void quad(float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1,
            int argb, float s0, float s1, float s2, float s3) {
        if (vertices.remaining() < 6 * FLOATS) flush();
        float a = (argb >>> 24) / 255f * alpha;
        float r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        vertex(x0, y0, u0, v0, r, g, b, a, s0, s1, s2, s3);
        vertex(x0, y1, u0, v1, r, g, b, a, s0, s1, s2, s3);
        vertex(x1, y1, u1, v1, r, g, b, a, s0, s1, s2, s3);
        vertex(x0, y0, u0, v0, r, g, b, a, s0, s1, s2, s3);
        vertex(x1, y1, u1, v1, r, g, b, a, s0, s1, s2, s3);
        vertex(x1, y0, u1, v0, r, g, b, a, s0, s1, s2, s3);
    }

    private void vertex(float x, float y, float u, float v, float r, float g, float b, float a,
            float s0, float s1, float s2, float s3) {
        vertices.put(x).put(y).put(u).put(v).put(r).put(g).put(b).put(a).put(s0).put(s1).put(s2).put(s3);
    }
}
