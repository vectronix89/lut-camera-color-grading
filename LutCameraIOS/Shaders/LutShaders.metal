#include <metal_stdlib>
using namespace metal;

struct LutUniforms {
    float intensity;
    float lutSize;
};

vertex float4 lutVertexShader(uint vertexID [[vertex_id]]) {
    float2 positions[3] = {
        float2(-1.0, -1.0),
        float2( 3.0, -1.0),
        float2(-1.0,  3.0)
    };
    float2 pos = positions[vertexID];
    return float4(pos, 0.0, 1.0);
}

fragment float4 lutFragmentShader(
    float4 position [[position]],
    texture2d<float, access::sample> sourceTex [[texture(0)]],
    texture3d<float, access::sample> lutTex [[texture(1)]],
    constant LutUniforms& uniforms [[buffer(0)]]
) {
    constexpr sampler quadSampler(mag_filter::linear, min_filter::linear, address::clamp_to_edge);
    constexpr sampler lutSampler(mag_filter::linear, min_filter::linear, address::clamp_to_edge);

    float2 uv = float2(position.x / float(sourceTex.get_width()), position.y / float(sourceTex.get_height()));
    float3 baseRGB = sourceTex.sample(quadSampler, uv).rgb;

    if (uniforms.lutSize <= 1.0 || uniforms.intensity <= 0.0001) {
        return float4(baseRGB, 1.0);
    }

    float scale = (uniforms.lutSize - 1.0) / uniforms.lutSize;
    float offset = 0.5 / uniforms.lutSize;
    float3 lutCoord = clamp(baseRGB, 0.0, 1.0) * scale + offset;
    float3 gradedRGB = lutTex.sample(lutSampler, lutCoord).rgb;
    float3 finalRGB = mix(baseRGB, gradedRGB, clamp(uniforms.intensity, 0.0, 1.0));
    return float4(finalRGB, 1.0);
}
