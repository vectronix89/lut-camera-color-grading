#include <metal_stdlib>
using namespace metal;

struct LutUniforms {
    float intensity;
    float lutSize;
    float2 uvScale;
    float2 uvOffset;
    float2 _pad0;
    float4 domainMin;
    float4 domainMax;
};

struct VertexOut {
    float4 position [[position]];
    float2 texCoord;
};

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

    float2 uv = clamp(in.texCoord * uniforms.uvScale + uniforms.uvOffset, 0.0, 1.0);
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
