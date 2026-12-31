package dev.supergooey.materialglass.glass

import org.intellij.lang.annotations.Language

/**
 * One piece of the same glass for controls that scroll: the bevel,
 * refraction, color fringe and mirrored rim light of [GlassShaderSource], for
 * a single rounded rect. What it bends isn't captured, it's computed: a
 * round-ended bar in two colors, like the track under a slider's thumb. So
 * there's no layer to record and no blur, and it draws in place.
 *
 * Its output is translucent premultiplied RGBA (Porter-Duff SRC_OVER): tint
 * over the computed bar, with whatever the canvas already holds showing
 * through the rest (straight, not refracted). With no captured backdrop to
 * stand out from, the edge also gets a little shade where the rim light
 * doesn't reach.
 */
@Language("AGSL")
internal val InlineGlassShaderSource = """
    uniform float2 center;
    uniform float2 halfSize;
    // x = top-left, y = top-right, z = bottom-right, w = bottom-left.
    uniform float4 radii;
    uniform float bevelWidth;
    // Extrusion over bevel width: the steepness of the bevel's profile.
    uniform float slope;
    uniform float strength;
    uniform float aberration;
    uniform float rimStrength;
    uniform float rimFloor;
    uniform float shadeStrength;
    uniform float4 tint;

    // What's behind: left, top, right, bottom, and the x where its color changes.
    uniform float4 bar;
    uniform float barSplit;
    uniform float4 barLeft;
    uniform float4 barRight;

    const float GRAD_EPS = 0.75;
    const float MAX_SLOPE = 1.4;
    const float MIN_REFRACT_Z = 0.2;
    const float2 LIGHT = float2(0.70710678, 0.70710678);

    float2 safeNormalize2(float2 v, float2 fallback) {
        float l2 = dot(v, v);
        return l2 > 1.0e-8 ? v * inversesqrt(l2) : fallback;
    }

    float3 safeNormalize3(float3 v, float3 fallback) {
        float l2 = dot(v, v);
        return l2 > 1.0e-8 ? v * inversesqrt(l2) : fallback;
    }

    // Smoothly saturates vector magnitude toward `limit` without a hard kink.
    float2 softClamp2(float2 v, float limit) {
        float safeLimit = max(limit, 1.0e-4);
        float len = length(v);
        if (len <= 1.0e-5) return float2(0.0);
        float scaled = safeLimit * len / sqrt(len * len + safeLimit * safeLimit);
        return v * (scaled / len);
    }

    // Negative inside, 0 at the edge.
    float roundedRect(float2 p, float2 size, float4 r) {
        float2 safeSize = max(size, float2(1.0e-4));
        float2 side = p.x > 0.0 ? r.yz : r.xw;
        float corner = p.y > 0.0 ? side.y : side.x;
        corner = clamp(corner, 0.0, min(safeSize.x, safeSize.y));
        float2 q = abs(p) - safeSize + corner;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
    }

    // C2-continuous squircle bevel profile (p = 4) slope magnitude dH/dd >= 0.
    // Smoothly vanishes at d = bevelWidth so there is no Mach band.
    float squircleSlope(float t, float baseSlope) {
        float u = clamp(1.0 - t, 0.0, 1.0);
        float u2 = u * u;
        float u3 = u2 * u;
        float oneMinusU4 = max(1.0 - u2 * u2, 1.0e-4);
        float raw = baseSlope * u3 * pow(oneMinusU4, -0.75);
        // Smooth saturation so vertical edge tangent never blows up.
        return raw * MAX_SLOPE / sqrt(raw * raw + MAX_SLOPE * MAX_SLOPE);
    }

    // Physical Snell ray projection in screen-plane pixels with incident (0, 0, -1).
    float2 snellProject(float3 incident, float3 n, float ior) {
        float eta = 1.0 / max(ior, 1.01);
        float3 r = refract(incident, n, eta);
        float denom = max(-r.z, MIN_REFRACT_Z);
        return r.xy / denom;
    }

    float4 srcOver(float4 src, float4 dst) {
        float outA = src.a + dst.a * (1.0 - src.a);
        float3 outRgb = src.rgb + dst.rgb * (1.0 - src.a);
        outA = clamp(outA, 0.0, 1.0);
        return float4(clamp(outRgb, float3(0.0), float3(outA)), outA);
    }

    float4 behind(float2 at) {
        float2 size = (bar.zw - bar.xy) * 0.5;
        if (size.x <= 0.0 || size.y <= 0.0) return float4(0.0);
        float2 c = (bar.xy + bar.zw) * 0.5;
        float4 br = float4(min(size.x, size.y));
        float d = roundedRect(at - c, size, br);
        float gx = roundedRect(at - c + float2(GRAD_EPS, 0.0), size, br)
                 - roundedRect(at - c - float2(GRAD_EPS, 0.0), size, br);
        float gy = roundedRect(at - c + float2(0.0, GRAD_EPS), size, br)
                 - roundedRect(at - c - float2(0.0, GRAD_EPS), size, br);
        float aa = max(length(float2(gx, gy)) / (2.0 * GRAD_EPS), 0.75);
        float inside = smoothstep(-aa, aa, -d);
        float4 barCol = mix(barLeft, barRight, clamp(at.x - barSplit + 0.5, 0.0, 1.0));
        return barCol * inside;
    }

    half4 main(float2 point) {
        float2 p = point - center;
        float edge = roundedRect(p, halfSize, radii);
        float gx = roundedRect(p + float2(GRAD_EPS, 0.0), halfSize, radii)
                 - roundedRect(p - float2(GRAD_EPS, 0.0), halfSize, radii);
        float gy = roundedRect(p + float2(0.0, GRAD_EPS), halfSize, radii)
                 - roundedRect(p - float2(0.0, GRAD_EPS), halfSize, radii);
        float2 rawGrad = float2(gx, gy) / (2.0 * GRAD_EPS);
        float aa = max(length(rawGrad), 0.75);
        float mask = smoothstep(-aa, aa, -edge);
        if (mask <= 0.0) return half4(0.0);

        float bw = max(bevelWidth, 1.0e-4);
        float d = max(-edge, 0.0);
        // Premultiplied tint color (RGB bounded by A).
        float tA = clamp(tint.a, 0.0, 1.0);
        float4 premulTint = float4(clamp(tint.rgb, float3(0.0), float3(1.0)) * tA, tA);

        // Past the bevel the surface is flat.
        if (d >= bw) {
            float4 under = behind(point);
            float4 flatCol = srcOver(premulTint, under);
            return half4(flatCol * mask);
        }

        float2 outward = safeNormalize2(rawGrad, float2(1.0, 0.0));
        float t = clamp(d / bw, 0.0, 1.0);
        float steep = squircleSlope(t, max(slope, 0.0));
        float3 n = safeNormalize3(float3(outward * steep, 1.0), float3(0.0, 0.0, 1.0));

        // Incident vector points from viewer into the glass surface (-Z).
        float3 incident = float3(0.0, 0.0, -1.0);
        float baseIor = 1.5;
        float disp = clamp(aberration * 0.015, 0.0, 0.25);
        float maxOffset = max(bw * 0.85, 6.0);
        float maxAb = max(bw * 0.35, 3.0);

        float2 baseRay = snellProject(incident, n, baseIor);
        float2 offsetG = softClamp2(baseRay * strength, maxOffset);
        float2 deltaR = softClamp2((snellProject(incident, n, max(baseIor - disp, 1.01)) - baseRay) * strength, maxAb);
        float2 deltaB = softClamp2((snellProject(incident, n, baseIor + disp) - baseRay) * strength, maxAb);

        float4 red = behind(point + offsetG + deltaR);
        float4 green = behind(point + offsetG);
        float4 blue = behind(point + offsetG + deltaB);
        float underA = clamp(max(red.a, max(green.a, blue.a)), 0.0, 1.0);
        float4 under = float4(clamp(float3(red.r, green.g, blue.b), float3(0.0), float3(underA)), underA);
        float4 color = srcOver(premulTint, under);

        if (shadeStrength > 0.001 || rimStrength > 0.001) {
            float2 rimDir = safeNormalize2(n.xy, float2(1.0, 0.0));
            float axis = dot(rimDir, LIGHT);
            float axis2 = axis * axis;
            float directional = axis2 * axis2;
            float tilt = clamp(1.0 - n.z, 0.0, 1.0);
            if (shadeStrength > 0.001) {
                float shade = clamp(tilt * (1.0 - directional) * shadeStrength, 0.0, 1.0);
                color = srcOver(float4(0.0, 0.0, 0.0, shade), color);
            }
            if (rimStrength > 0.001) {
                float rim = clamp(tilt * (rimFloor + (1.0 - rimFloor) * directional) * rimStrength, 0.0, 0.85);
                color = srcOver(float4(rim, rim, rim, rim), color);
            }
        }
        color.a = clamp(color.a, 0.0, 1.0);
        color.rgb = min(max(color.rgb, float3(0.0)), float3(color.a));
        return half4(color * mask);
    }
""".trimIndent()
