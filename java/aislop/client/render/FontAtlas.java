package aislop.client.render;

import static org.lwjgl.opengl.GL33C.*;
import static org.lwjgl.stb.STBTruetype.*;

import aislop.client.Main;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTTPackContext;
import org.lwjgl.stb.STBTTPackedchar;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/** All text styles baked into one texture, at the exact pixel size they are drawn. */
final class FontAtlas {
    private static final int FIRST = 32, COUNT = 224; // Latin-1
    private static final int SIZE = 1024;

    /** Per glyph: u0 v0 u1 v1 x0 y0 x1 y1 advance. */
    private final float[][] glyphs = new float[TextStyle.values().length][COUNT * 9];
    /** Distance from the vertical centre of a line down to its baseline. */
    private final float[] baseline = new float[TextStyle.values().length];
    final int texture;

    FontAtlas(float scale) {
        ByteBuffer pixels = MemoryUtil.memCalloc(SIZE * SIZE);
        try (STBTTPackContext context = STBTTPackContext.malloc()) {
            stbtt_PackBegin(context, pixels, SIZE, SIZE, 0, 1);
            for (TextStyle style : TextStyle.values()) pack(context, style, style.size * scale);
            stbtt_PackEnd(context);

            texture = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, texture);
            glBindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
            glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
            glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
            glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, SIZE, SIZE, 0, GL_RED, GL_UNSIGNED_BYTE, pixels);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    private void pack(STBTTPackContext context, TextStyle style, float pixelSize) {
        ByteBuffer ttf = readFont(style);
        try (STBTTPackedchar.Buffer chars = STBTTPackedchar.malloc(COUNT);
                STBTTFontinfo info = STBTTFontinfo.malloc();
                MemoryStack stack = MemoryStack.stackPush()) {
            if (!stbtt_InitFont(info, ttf)) throw new IllegalStateException("unreadable font for " + style);
            // A negative size means em height, the way font sizes are normally given.
            if (!stbtt_PackFontRange(context, ttf, 0, -pixelSize, FIRST, chars)) {
                throw new IllegalStateException("font atlas is full");
            }
            var ascent = stack.mallocInt(1);
            var descent = stack.mallocInt(1);
            stbtt_GetFontVMetrics(info, ascent, descent, stack.mallocInt(1));
            float unit = stbtt_ScaleForMappingEmToPixels(info, pixelSize);
            baseline[style.ordinal()] = (ascent.get(0) + descent.get(0)) * unit / 2;

            float[] out = glyphs[style.ordinal()];
            for (int i = 0, o = 0; i < COUNT; i++) {
                STBTTPackedchar c = chars.get(i);
                out[o++] = (c.x0() & 0xFFFF) / (float) SIZE;
                out[o++] = (c.y0() & 0xFFFF) / (float) SIZE;
                out[o++] = (c.x1() & 0xFFFF) / (float) SIZE;
                out[o++] = (c.y1() & 0xFFFF) / (float) SIZE;
                out[o++] = c.xoff();
                out[o++] = c.yoff();
                out[o++] = c.xoff2();
                out[o++] = c.yoff2();
                out[o++] = c.xadvance();
            }
        } finally {
            MemoryUtil.memFree(ttf);
        }
    }

    private static ByteBuffer readFont(TextStyle style) {
        try (InputStream in = Main.class.getResourceAsStream("fonts/" + style.file)) {
            if (in == null) throw new IllegalStateException(style.file + " is missing from the jar");
            byte[] bytes = in.readAllBytes();
            return MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
        } catch (IOException e) {
            throw new IllegalStateException("could not read " + style.file, e);
        }
    }

    float[] glyphs(TextStyle style) {
        return glyphs[style.ordinal()];
    }

    float baseline(TextStyle style) {
        return baseline[style.ordinal()];
    }

    /** Offset of a character's nine values in {@link #glyphs}. */
    static int offset(char c) {
        int index = c - FIRST;
        return (index >= 0 && index < COUNT ? index : '?' - FIRST) * 9;
    }

    void delete() {
        glDeleteTextures(texture);
    }
}
