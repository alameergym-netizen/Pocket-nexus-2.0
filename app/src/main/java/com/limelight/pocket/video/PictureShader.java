package com.limelight.pocket.video;

import android.opengl.GLES20;

/**
 * The picture settings as one pass over the decoder's frame. Sharpening adapts to the contrast
 * around each pixel (the idea of AMD's FidelityFX CAS), so edges get crisp without halos, and
 * leaves nearly flat areas alone, so the video's compression noise doesn't come out. Contrast is
 * a curve that keeps black and white where they are, and dark areas are lifted without touching
 * black or the highlights.
 */
final class PictureShader {
    private PictureShader() {
    }

    static int program() {
        return FrameGenRenderer.program(FrameGenRenderer.VS_OES, FS);
    }

    /** The program must be in use. width x height: the decoded frame. */
    static void apply(int program, Picture p, int width, int height) {
        float[] tint = p.tint();
        GLES20.glUniform2f(GLES20.glGetUniformLocation(program, "uTexel"), 1f / width, 1f / height);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSharp"), p.sharp());
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uLift"), p.lift());
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uContrast"), p.contrast());
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uSaturation"), p.saturation());
        GLES20.glUniform3f(GLES20.glGetUniformLocation(program, "uTint"), tint[0], tint[1], tint[2]);
    }

    static final String FS =
            "#extension GL_OES_EGL_image_external : require\n" +
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
            "precision highp float;\n" +
            "#else\n" +
            "precision mediump float;\n" +
            "#endif\n" +
            "uniform samplerExternalOES uTex;\n" +
            "uniform mat4 uTexMatrix;\n" +
            "uniform vec2 uTexel;\n" +
            "uniform float uSharp;\n" +
            "uniform float uLift;\n" +
            "uniform float uContrast;\n" +
            "uniform float uSaturation;\n" +
            "uniform vec3 uTint;\n" +
            "varying vec2 vUv;\n" +
            "const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);\n" +
            "vec3 at(vec2 uv) { return texture2D(uTex, (uTexMatrix * vec4(uv, 0.0, 1.0)).xy).rgb; }\n" +
            "void main() {\n" +
            "    vec3 c = at(vUv);\n" +
            "    if (uSharp > 0.0) {\n" +
            "        vec3 n = at(vUv + vec2(0.0, uTexel.y));\n" +
            "        vec3 s = at(vUv - vec2(0.0, uTexel.y));\n" +
            "        vec3 e = at(vUv + vec2(uTexel.x, 0.0));\n" +
            "        vec3 w = at(vUv - vec2(uTexel.x, 0.0));\n" +
            "        vec3 lo = min(c, min(min(n, s), min(e, w)));\n" +
            "        vec3 hi = max(c, max(max(n, s), max(e, w)));\n" +
            "        vec3 room = sqrt(clamp(min(lo, 1.0 - hi) / max(hi, vec3(0.004)), 0.0, 1.0));\n" +
            "        float edge = smoothstep(0.012, 0.06, dot(hi - lo, LUMA));\n" +
            "        vec3 k = room * (-0.2 * uSharp * edge);\n" +
            "        c = clamp((c + (n + s + e + w) * k) / (1.0 + 4.0 * k), 0.0, 1.0);\n" +
            "    }\n" +
            "    float dark = 1.0 - dot(c, LUMA);\n" +
            "    c *= 1.0 + uLift * dark * dark * dark;\n" +
            "    c = clamp(c, 0.0, 1.0);\n" +
            "    c = mix(c, c * c * (3.0 - 2.0 * c), uContrast);\n" +
            "    c = mix(vec3(dot(c, LUMA)), c, uSaturation);\n" +
            "    gl_FragColor = vec4(clamp(c * uTint, 0.0, 1.0), 1.0);\n" +
            "}\n";
}
