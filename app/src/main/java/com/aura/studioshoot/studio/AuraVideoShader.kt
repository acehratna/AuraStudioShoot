package com.aura.studioshoot.studio

import androidx.annotation.Keep

@Keep
object AuraVideoShader {

    const val VERTEX_SHADER = """
        attribute vec4 aPosition;
        attribute vec4 aTextureCoord;
        uniform mat4 uSTMatrix;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vTexCoord = (uSTMatrix * aTextureCoord).xy;
        }
    """

    const val FRAGMENT_SHADER = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 vTexCoord;
        uniform samplerExternalOES sTexture;

        uniform float uExposure;
        uniform float uContrast;
        uniform float uHighlights;
        uniform float uShadows;
        uniform float uTemperature;
        uniform float uTint;
        uniform float uVibrance;
        uniform float uSaturation;
        uniform float uVignette;
        uniform float uMonochrome;

        void main() {
            vec3 c = texture2D(sTexture, vTexCoord).rgb;

            // Exposure EV
            c *= pow(2.0, uExposure);

            // Shadows & Highlights recovery
            float luma = dot(c, vec3(0.299, 0.587, 0.114));
            float shMask = (1.0 - luma) * (1.0 - luma);
            float hiMask = luma * luma;
            c += uShadows * 0.28 * shMask;
            c += uHighlights * 0.25 * hiMask;
            c = clamp(c, 0.0, 1.0);

            // S-Curve Contrast
            if (uContrast > 0.0) {
                vec3 s = c * c * (3.0 - 2.0 * c);
                c = mix(c, s, uContrast * 0.65);
            } else {
                c = 0.5 + (c - 0.5) * (1.0 + uContrast * 0.5);
            }

            // White Balance (Temperature & Tint)
            c.r *= (1.0 + uTemperature * 0.15);
            c.b *= (1.0 - uTemperature * 0.15);
            c.g *= (1.0 - uTint * 0.08);
            c = clamp(c, 0.0, 1.0);

            // Optical Vignette
            if (uVignette > 0.005) {
                vec2 d = vTexCoord - vec2(0.5, 0.5);
                float vig = clamp(1.0 - dot(d, d) * uVignette * 1.4, 0.35, 1.0);
                c *= vig;
            }

            // Monochrome / Skin-Safe Vibrance + Saturation
            float yOut = dot(c, vec3(0.299, 0.587, 0.114));
            if (uMonochrome > 0.5) {
                c = vec3(yOut);
            } else {
                float maxC = max(c.r, max(c.g, c.b));
                float minC = min(c.r, min(c.g, c.b));
                float sat = maxC > 0.001 ? (maxC - minC) / maxC : 0.0;
                float boost = 1.0 + uSaturation + uVibrance * (1.0 - sat);
                c = mix(vec3(yOut), c, max(boost, 0.0));
            }

            gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
        }
    """
}
