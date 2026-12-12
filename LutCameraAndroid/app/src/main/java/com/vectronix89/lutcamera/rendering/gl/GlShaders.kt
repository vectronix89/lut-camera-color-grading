package com.vectronix89.lutcamera.rendering.gl

object GlShaders {
    const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec2 aTexCoord;
out vec2 vTexCoord;
void main() {
    gl_Position = aPosition;
    vTexCoord = aTexCoord;
}
"""

    const val FRAGMENT_SHADER_2D = """#version 300 es
precision mediump float;
in vec2 vTexCoord;
uniform sampler2D uSourceTexture;
uniform mediump sampler3D uLutTexture;
uniform float uLutSize;
uniform float uIntensity;
out vec4 fragColor;
void main() {
    vec3 baseRgb = texture(uSourceTexture, vTexCoord).rgb;
    if (uLutSize <= 1.0 || uIntensity <= 0.0001) {
        fragColor = vec4(baseRgb, 1.0);
        return;
    }
    float scale = (uLutSize - 1.0) / uLutSize;
    float offset = 0.5 / uLutSize;
    vec3 lutCoord = clamp(baseRgb, 0.0, 1.0) * scale + offset;
    vec3 gradedRgb = texture(uLutTexture, lutCoord).rgb;
    fragColor = vec4(mix(baseRgb, gradedRgb, clamp(uIntensity, 0.0, 1.0)), 1.0);
}
"""

    const val FRAGMENT_SHADER_OES = """#version 300 es
#extension GL_OES_EGL_image_external : require
precision mediump float;
in vec2 vTexCoord;
uniform samplerExternalOES uCameraTex;
uniform mediump sampler3D uLutTexture;
uniform float uLutSize;
uniform float uIntensity;
out vec4 fragColor;
void main() {
    vec3 baseRgb = texture(uCameraTex, vTexCoord).rgb;
    if (uLutSize <= 1.0 || uIntensity <= 0.0001) {
        fragColor = vec4(baseRgb, 1.0);
        return;
    }
    float scale = (uLutSize - 1.0) / uLutSize;
    float offset = 0.5 / uLutSize;
    vec3 lutCoord = clamp(baseRgb, 0.0, 1.0) * scale + offset;
    vec3 gradedRgb = texture(uLutTexture, lutCoord).rgb;
    fragColor = vec4(mix(baseRgb, gradedRgb, clamp(uIntensity, 0.0, 1.0)), 1.0);
}
"""
}
