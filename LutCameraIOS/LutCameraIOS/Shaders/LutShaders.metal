#include <metal_stdlib>
using namespace metal;

struct LutUniforms {
    float intensity;
    float lutSize;
    float2 uvScale;
    float2 uvOffset;
    uint orientationMode;
    uint _pad0;
    float4 domainMin;
    float4 domainMax;
};

struct VertexOut {
    float4 position [[position]];
    float2 texCoord;
};

static inline float2 applyOrientationUV(float2 uv, uint mode) {
    float2 p = uv;
    if ((mode & 4u) != 0u) {
        p.x = 1.0 - p.x;
    }
    switch (mode & 3u) {
        case 1u: // 90 deg CW (.right)
            return float2(p.y, 1.0 - p.x);
        case 2u: // 180 deg (.down)
            return float2(1.0 - p.x, 1.0 - p.y);
        case 3u: // 270 deg CW (.left)
            return float2(1.0 - p.y, p.x);
        default: // 0 deg (.up)
            return p;
    }
}

vertex VertexOut lutVertexShader(uint vertexID [[vertex_id]]) {
    float2 positions[3] = {
        float2(-1.0, -1.0),
        float2( 3.0, -1.0),
        float2(-1.0,  3.0)
    };
    float2 pos = positions[vertexID];
    VertexOut out;
    out.position = float4(pos, 0.0, 1.0);
    out.texCoord = float2((pos.x + 1.0) * 0.5, 1.0 - (pos.y + 1.0) * 0.5);
    return out;
}

fragment float4 lutFragmentShader(
    VertexOut in [[stage_in]],
    texture2d<float, access::sample> sourceTex [[texture(0)]],
    texture3d<float, access::sample> lutTex [[texture(1)]],
    constant LutUniforms& uniforms [[buffer(0)]]
) {
    constexpr sampler quadSampler(mag_filter::linear, min_filter::linear, address::clamp_to_edge);
    constexpr sampler lutSampler(mag_filter::linear, min_filter::linear, address::clamp_to_edge);

    float2 orientedUV = applyOrientationUV(in.texCoord, uniforms.orientationMode);
    float2 uv = clamp(orientedUV * uniforms.uvScale + uniforms.uvOffset, 0.0, 1.0);
    float4 sampled = sourceTex.sample(quadSampler, uv);
    float3 baseRGB = sampled.rgb;

    if (uniforms.lutSize <= 1.0 || uniforms.intensity <= 0.0001) {
        return float4(baseRGB, sampled.a);
    }

    float3 domainSpan = max(uniforms.domainMax.xyz - uniforms.domainMin.xyz, float3(1e-5));
    float3 normalizedRGB = clamp((baseRGB - uniforms.domainMin.xyz) / domainSpan, 0.0, 1.0);
    float scale = (uniforms.lutSize - 1.0) / uniforms.lutSize;
    float offset = 0.5 / uniforms.lutSize;
    float3 lutCoord = normalizedRGB * scale + offset;
    float3 gradedRGB = lutTex.sample(lutSampler, lutCoord).rgb;
    float3 finalRGB = mix(baseRGB, gradedRGB, clamp(uniforms.intensity, 0.0, 1.0));
    return float4(finalRGB, sampled.a);
}
