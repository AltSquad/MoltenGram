package dev.supergooey.materialglass.glass

import org.intellij.lang.annotations.Language

/**
 * One piece of the same glass for controls that scroll: the bevel,
 * refraction, color fringe and mirrored rim light of [GlassShaderSource], for
 * a single rounded rect. What it bends isn't captured, it's computed: a
 * round-ended bar in two colors, like the track under a slider's thumb. So
 * there's no layer to record and no blur, and it draws in place.
 *
 * Its output is translucent: tint over the computed bar, with whatever the
 * canvas already holds showing through the rest (straight, not refracted).
 * With no captured backdrop to stand out from, the edge also gets a little
 * shade where the rim light doesn't reach. Colors are premultiplied.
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

    // The profile is vertical at the very edge; the captured shader's
    // sampling step rounds that off, and this does the same.
    const float MAX_SLOPE = 1.2;
    const float2 LIGHT = float2(0.70710678, 0.70710678);

    // Negative inside, 0 at the edge.
    float roundedRect(float2 p, float2 size, float4 r) {
        float2 side = p.x > 0.0 ? r.yz : r.xw;
        float corner = p.y > 0.0 ? side.y : side.x;
        corner = clamp(corner, 0.0, min(size.x, size.y));
        float2 q = abs(p) - size + corner;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
    }

    float4 behind(float2 at) {
        float2 size = (bar.zw - bar.xy) * 0.5;
        if (size.x <= 0.0 || size.y <= 0.0) return float4(0.0);
        float d = roundedRect(at - (bar.xy + bar.zw) * 0.5, size, float4(min(size.x, size.y)));
        float inside = clamp(0.5 - d, 0.0, 1.0);
        return mix(barLeft, barRight, clamp(at.x - barSplit + 0.5, 0.0, 1.0)) * inside;
    }

    half4 main(float2 point) {
        float2 p = point - center;
        float edge = roundedRect(p, halfSize, radii);
        float mask = clamp(0.5 - edge, 0.0, 1.0);
        if (mask <= 0.0) return half4(0.0);

        float d = max(-edge, 0.0);
        // Past the bevel the surface is flat.
        if (d >= bevelWidth) {
            float4 under = behind(point);
            return half4(tint + under * (1.0 - tint.a)) * mask;
        }

        float2 outward = float2(
            roundedRect(p + float2(1.0, 0.0), halfSize, radii) - edge,
            roundedRect(p + float2(0.0, 1.0), halfSize, radii) - edge
        );
        // The slope of the captured shader's height field, in closed form.
        float c = 1.0 - d / bevelWidth;
        float steep = min(slope * c / sqrt(max(1.0 - c * c, 1.0e-4)), MAX_SLOPE);
        float3 n = normalize(float3(outward * steep, 1.0));
        float2 bent = refract(float3(0.0, 0.0, 1.0), n, 1.0 / 1.5).xy;
        float4 red = behind(point + bent * (strength + aberration));
        float4 green = behind(point + bent * strength);
        float4 blue = behind(point + bent * (strength - aberration));
        float4 color = float4(red.r, green.g, blue.b, max(red.a, max(green.a, blue.a)));
        color = tint + color * (1.0 - tint.a);

        if (shadeStrength > 0.001 || rimStrength > 0.001) {
            float l2 = dot(n.xy, n.xy);
            float2 rimDir = l2 > 1e-8 ? n.xy * inversesqrt(l2) : float2(1.0, 0.0);
            float axis = dot(rimDir, LIGHT);
            float directional = axis * axis * axis * axis;
            float tilt = 1.0 - n.z;
            if (shadeStrength > 0.001) {
                float shade = tilt * (1.0 - directional) * shadeStrength;
                color = float4(color.rgb * (1.0 - shade), max(color.a, shade));
            }
            if (rimStrength > 0.001) {
                float rim = tilt * (rimFloor + (1.0 - rimFloor) * directional) * rimStrength;
                color = float4(color.rgb + rim * (1.0 - color.rgb), max(color.a, rim));
            }
        }
        return half4(clamp(color, 0.0, 1.0)) * mask;
    }
""".trimIndent()
