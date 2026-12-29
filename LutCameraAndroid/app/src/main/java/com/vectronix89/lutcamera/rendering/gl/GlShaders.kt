package com.vectronix89.lutcamera.rendering.gl

object GlShaders {
    const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec2 aTexCoord;
uniform mat4 uTexMatrix;
out vec2 vTexCoord;
void main() {
    gl_Position = aPosition;
    vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
}
"""

    const val FRAGMENT_SHADER_2D = """#version 300 es
precision mediump float;
in vec2 vTexCoord;
uniform sampler2D uSourceTexture;
uniform mediump sampler3D ulutTexture;
uniform float ulutSize;
uniform float uintensity;
uniform vec3 uDomainMin;
uniform vec3 uDomainMax;
out vec4 fragColor;
void main() {
    vec3 baseRgb = texture(uSourceTexture, vTexCoord).rgb;
    if (ulutSize <= 1.0 || uintensity <= 0.0001) {
        fragColor = vec4(baseRgb, 1.0);
        return;
    }
    vec3 span = max(uDomainMax - uDomainMin, vec3(1e-5));
    vec3 normRgb = clamp((baseRgb - uDomainMin) / span, 0.0, 1.0);
    float scale = (ulutSize - 1.0) / ulutSize;
    float offset = 0.5 / ulutSize;
    vec3 lutCoord = normRgb * scale + offset;
    vec3 gradedRgb = texture(ulutTexture, lutCoord).rgb;
    fragColor = vec4(mix(baseRgb, gradedRgb, clamp(uintensity, 0.0, 1.0)), 1.0);
}
"""

    const val FRAGMENT_SHADER_OES = """#version 300 es
#extension GL_OES_EGL_image_external : require
precision mediump float;
in vec2 vTexCoord;
uniform samplerExternalOES uCameraTex;
uniform mediump sampler3D ulutTexture;
uniform float ulutSize;
uniform float uintensity;
uniform vec3 uDomainMin;
uniform vec3 uDomainMax;
out vec4 fragColor;
void main() {
    vec3 baseRgb = texture(uCameraTex, vTexCoord).rgb;
    if (ulutSize <= 1.0 || uintensity <= 0.0001) {
        fragColor = vec4(baseRgb, 1.0);
        return;
    }
    vec3 span = max(uDomainMax - uDomainMin, vec3(1e-5));
    vec3 normRgb = clamp((baseRgb - uDomainMin) / span, 0.0, 1.0);
    float scale = (ulutSize - 1.0) / ulutSize;
    float offset = 0.5 / ulutSize;
    vec3 lutCoord = normRgb * scale + offset;
    vec3 gradedRgb = texture(ulutTexture, lutCoord).rgb;
    fragColor = vec4(mix(baseRgb, gradedRgb, clamp(uintensity, 0.0, 1.0)), 1.0);
}
"""
}
