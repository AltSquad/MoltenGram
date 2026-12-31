package dev.supergooey.materialglass.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import org.intellij.lang.annotations.Language

/**
 * Upper bound on shapes merged into one surface (one [GlassGroup]). The
 * shader's uniform arrays are fixed-size; members beyond this draw on their
 * own.
 */
const val MAX_GLASS_SHAPES = 8

/**
 * Reusable uniform scratch arrays for one [GlassBatchRenderer] so per-frame
 * glass draws do not allocate 5 temporary [FloatArray] instances.
 */
internal class GlassUniformBuffers {
    val centers = FloatArray(MAX_GLASS_SHAPES * 2)
    val halfSizes = FloatArray(MAX_GLASS_SHAPES * 2)
    val radii = FloatArray(MAX_GLASS_SHAPES * 4)
    val tints = FloatArray(MAX_GLASS_SHAPES * 4)
    val merges = FloatArray(MAX_GLASS_SHAPES)
}

/**
 * Renders every registered glass shape in one pass: the shapes are merged into
 * a single smooth-union SDF (so neighbors blob together within `mergeRadius`),
 * extruded into a C2-continuous squircle-beveled height field, and the
 * background is refracted through that surface's normals with physical Snell
 * projection and Cauchy R/G/B dispersion, tinted per shape using exact
 * premultiplied SRC_OVER compositing, and finished with directional rim light.
 */
@Language("AGSL")
internal val GlassShaderSource = """
    uniform shader background;
    uniform float2 surfaceSize;
    uniform shader customSdf;
    uniform int customIdx;
    uniform float2 customCenter;
    uniform float2 customHalfSize;
    uniform float2 customTexSize;
    uniform float customPadFrac;
    uniform float customRangePx;

    // Per-shape geometry (indices 0..count-1 are valid).
    uniform int count;
    uniform float2 centers[$MAX_GLASS_SHAPES];
    uniform float2 halfSizes[$MAX_GLASS_SHAPES];
    // Corner radii: x = top-left, y = top-right, z = bottom-right, w = bottom-left.
    uniform float4 cornerRadii[$MAX_GLASS_SHAPES];
    // rgb = tint color, a = tint strength (0 = clear glass).
    uniform float4 tints[$MAX_GLASS_SHAPES];
    // How far each shape reaches to blob with its neighbors (see sceneSDF).
    uniform float mergeRadii[$MAX_GLASS_SHAPES];

    // Shared appearance.
    uniform float extrusion;
    uniform float bevelWidth;
    uniform float strength;
    uniform float aberration;
    uniform float ior;
    uniform float lightAngle;
    uniform float fresnelPower;
    uniform float rimSharpness;
    uniform float rimStrength;
    uniform float rimFloor;

    const int MAX_GLASS = $MAX_GLASS_SHAPES;
    const float GRAD_EPS = 0.75;
    const float MAX_SLOPE = 1.6;
    const float MIN_REFRACT_Z = 0.2;

    float2 safeNormalize2(float2 v, float2 fallback) {
        float l2 = dot(v, v);
        return l2 > 1.0e-8 ? v * inversesqrt(l2) : fallback;
    }

    float3 safeNormalize3(float3 v, float3 fallback) {
        float l2 = dot(v, v);
        return l2 > 1.0e-8 ? v * inversesqrt(l2) : fallback;
    }

    // Smooth radial soft-clamp toward `limit` to avoid hard edge clipping.
    float2 softClamp2(float2 v, float limit) {
        float safeLimit = max(limit, 1.0e-4);
        float len = length(v);
        if (len <= 1.0e-5) return float2(0.0);
        float scaled = safeLimit * len / sqrt(len * len + safeLimit * safeLimit);
        return v * (scaled / len);
    }

    // Physical Snell ray projection onto the backdrop plane.
    float2 snellProject(float3 incident, float3 n, float nIor) {
        float eta = 1.0 / max(nIor, 1.01);
        float3 r = refract(incident, n, eta);
        float denom = max(-r.z, MIN_REFRACT_Z);
        return r.xy / denom;
    }

    // Exact Porter-Duff SRC_OVER for premultiplied RGBA.
    float4 srcOver(float4 src, float4 dst) {
        float outA = clamp(src.a + dst.a * (1.0 - src.a), 0.0, 1.0);
        float3 outRgb = src.rgb + dst.rgb * (1.0 - src.a);
        return float4(clamp(outRgb, float3(0.0), float3(outA)), outA);
    }

    // positive inside, 0 at edge, negative outside. Each quadrant uses its own
    // corner's radius (y points down, so p.y > 0 is the bottom half).
    float sdRoundedRect(float2 p, float2 halfSize, float4 radii) {
        float2 safeHalf = max(halfSize, float2(1.0e-4));
        float2 side = p.x > 0.0 ? radii.yz : radii.xw;
        float cornerRadius = p.y > 0.0 ? side.y : side.x;
        cornerRadius = clamp(cornerRadius, 0.0, min(safeHalf.x, safeHalf.y));
        float2 q = abs(p) - safeHalf + cornerRadius;
        return -(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - cornerRadius);
    }

    float sampleCustomSdf(float2 point) {
        float2 paddedHalf = max(customHalfSize * (1.0 + 2.0 * customPadFrac), float2(1.0));
        float2 rel = point - customCenter;
        // Analytical distance outside the padded box so smoothUnion stays C0-continuous far away.
        float2 outsideVec = max(abs(rel) - paddedHalf, float2(0.0));
        float outsideDist = length(outsideVec);
        float2 clampedRel = clamp(rel, -paddedHalf, paddedHalf);
        float2 maxCoord = max(customTexSize - 1.0, float2(0.0));
        float2 uv = clamp((clampedRel / paddedHalf * 0.5 + 0.5) * customTexSize - 0.5, float2(0.0), maxCoord);
        float2 f0 = floor(uv);
        float2 f1 = min(f0 + 1.0, maxCoord);
        float2 frac = uv - f0;
        float v00 = customSdf.eval(f0 + 0.5).r;
        float v10 = customSdf.eval(float2(f1.x, f0.y) + 0.5).r;
        float v01 = customSdf.eval(float2(f0.x, f1.y) + 0.5).r;
        float v11 = customSdf.eval(f1 + 0.5).r;
        float v = mix(mix(v00, v10, frac.x), mix(v01, v11, frac.x), frac.y);
        return (v - 0.5) * 2.0 * customRangePx - outsideDist;
    }

    float smoothUnion(float a, float b, float k) {
        if (k <= 0.0) {
            return max(a, b);
        }
        float h = clamp(0.5 + 0.5 * (a - b) / max(k, 1.0e-4), 0.0, 1.0);
        return mix(b, a, h) + k * h * (1.0 - h);
    }

    // Merged distance field across every active shape with smooth surfaceMerge
    // blending so FAB/pill merge seams never jump discontinuously.
    float sceneSDF(float2 point) {
        float d = -1.0e5;
        float surfaceMerge = 0.0;
        for (int i = 0; i < MAX_GLASS; i++) {
            if (i >= count) break;
            float di;
            if (i == customIdx) {
                di = sampleCustomSdf(point);
            } else {
                di = sdRoundedRect(point - centers[i], halfSizes[i], cornerRadii[i]);
            }
            float merge = mergeRadii[i];
            float k = max(merge, surfaceMerge);
            float h = k <= 0.0
                ? (d > di ? 1.0 : 0.0)
                : clamp(0.5 + 0.5 * (d - di) / max(k, 1.0e-4), 0.0, 1.0);
            d = smoothUnion(d, di, k);
            surfaceMerge = (i == 0) ? merge : mix(merge, surfaceMerge, h);
        }
        return d;
    }

    // sceneSDF, also blending each shape's tint into `tint` with the same
    // per-pair weight smoothUnion uses to blend distances.
    float sceneSDFTint(float2 point, out float4 tint) {
        float d = -1.0e5;
        float surfaceMerge = 0.0;
        tint = float4(0.0);
        for (int i = 0; i < MAX_GLASS; i++) {
            if (i >= count) break;
            float di;
            if (i == customIdx) {
                di = sampleCustomSdf(point);
            } else {
                di = sdRoundedRect(point - centers[i], halfSizes[i], cornerRadii[i]);
            }
            float merge = mergeRadii[i];
            float k = max(merge, surfaceMerge);
            float h = k <= 0.0
                ? (d > di ? 1.0 : 0.0)
                : clamp(0.5 + 0.5 * (d - di) / max(k, 1.0e-4), 0.0, 1.0);
            tint = (i == 0) ? tints[i] : mix(tints[i], tint, h);
            d = smoothUnion(d, di, k);
            surfaceMerge = (i == 0) ? merge : mix(merge, surfaceMerge, h);
        }
        return d;
    }

    // C2-continuous squircle bevel profile (p = 4): zero curvature discontinuity
    // at t = 1 (flat interior) eliminates Mach banding.
    float squircleSlope(float t, float baseSlope) {
        float u = clamp(1.0 - t, 0.0, 1.0);
        float u2 = u * u;
        float u3 = u2 * u;
        float oneMinusU4 = max(1.0 - u2 * u2, 1.0e-4);
        float raw = baseSlope * u3 * pow(oneMinusU4, -0.75);
        return raw * MAX_SLOPE / sqrt(raw * raw + MAX_SLOPE * MAX_SLOPE);
    }

    // Symmetric central-difference SDF gradient (GRAD_EPS = 0.75).
    float2 sceneGrad(float2 point) {
        float dL = sceneSDF(point - float2(GRAD_EPS, 0.0));
        float dR = sceneSDF(point + float2(GRAD_EPS, 0.0));
        float dD = sceneSDF(point - float2(0.0, GRAD_EPS));
        float dU = sceneSDF(point + float2(0.0, GRAD_EPS));
        return float2(dR - dL, dU - dD) / (2.0 * GRAD_EPS);
    }

    half4 main(float2 point) {
        float4 tint;
        float d = sceneSDFTint(point, tint);
        // Fast reject well outside the AA band.
        if (d < -3.0) {
            return half4(0.0);
        }

        float2 rawGrad = sceneGrad(point);
        // Analytical gradient-based AA (AGSL forbids fwidth/dFdx/dFdy).
        float aa = clamp(length(rawGrad) * 0.85, 0.65, 1.5);
        float mask = smoothstep(-aa, aa, d);
        if (mask <= 0.0) {
            return half4(0.0);
        }

        float bw = max(bevelWidth, 1.0e-4);
        float tA = clamp(tint.a, 0.0, 1.0);
        float4 premulTint = float4(clamp(tint.rgb, float3(0.0), float3(1.0)) * tA, tA);

        // Past the bevel the surface is flat: skip refraction and rim.
        if (d > bw + GRAD_EPS) {
            float4 seen = float4(background.eval(point));
            float4 flatCol = srcOver(premulTint, seen);
            return half4(flatCol * mask);
        }

        // Normal points outward along negative SDF gradient (since d > 0 inside).
        float2 outward = safeNormalize2(-rawGrad, float2(1.0, 0.0));
        float t = clamp(d / bw, 0.0, 1.0);
        float baseSlope = max(extrusion, 0.0) / bw;
        float steep = squircleSlope(t, baseSlope);
        float3 n = safeNormalize3(float3(outward * steep, 1.0), float3(0.0, 0.0, 1.0));

        float3 eyeDir = float3(0.0, 0.0, 1.0);
        float3 incident = float3(0.0, 0.0, -1.0);
        float baseIor = max(ior, 1.01);
        // Cauchy-style R/G/B dispersion derived from aberration.
        float disp = clamp(aberration * 0.015, 0.0, 0.25);

        float maxOffset = max(bw * 0.85, 6.0);
        float maxAb = max(bw * 0.35, 3.0);

        float2 baseRay = snellProject(incident, n, baseIor);
        float2 offsetG = softClamp2(baseRay * strength, maxOffset);
        float2 deltaR = softClamp2((snellProject(incident, n, max(baseIor - disp, 1.01)) - baseRay) * strength, maxAb);
        float2 deltaB = softClamp2((snellProject(incident, n, baseIor + disp) - baseRay) * strength, maxAb);

        float2 uvMin = float2(0.5);
        float2 uvMax = max(surfaceSize - float2(0.5), uvMin);
        float4 sR = float4(background.eval(clamp(point + offsetG + deltaR, uvMin, uvMax)));
        float4 sG = float4(background.eval(clamp(point + offsetG, uvMin, uvMax)));
        float4 sB = float4(background.eval(clamp(point + offsetG + deltaB, uvMin, uvMax)));

        float refractedA = clamp(max(sR.a, max(sG.a, sB.a)), 0.0, 1.0);
        float3 refractedRgb = clamp(float3(sR.r, sG.g, sB.b), float3(0.0), float3(refractedA));
        float4 color = srcOver(premulTint, float4(refractedRgb, refractedA));

        // Angled, mirrored Fresnel rim lighting (branch-free for AdrenoVK AGSL).
        float ndv = clamp(dot(n, eyeDir), 0.0, 1.0);
        float fresnel = pow(max(1.0 - ndv, 1.0e-4), max(fresnelPower, 1.0e-4));
        float2 lightDir = float2(cos(lightAngle), sin(lightAngle));
        float2 rimDir = safeNormalize2(n.xy, float2(1.0, 0.0));
        float axis = dot(rimDir, lightDir);
        float directional = pow(max(abs(axis), 1.0e-4), max(rimSharpness, 1.0e-4));
        float rim = clamp(fresnel * (rimFloor + (1.0 - rimFloor) * directional) * rimStrength, 0.0, 0.55);
        color = srcOver(float4(rim, rim, rim, rim), color);

        color.a = clamp(color.a, 0.0, 1.0);
        color.rgb = min(max(color.rgb, float3(0.0)), float3(color.a));
        return half4(color * mask);
    }
""".trimIndent()

// Sets the appearance uniforms shared by every glass shape (bevel, refraction,
// rim lighting). Everything outside `appearance` is fixed for now.
internal fun RuntimeShader.setGlassAppearanceUniforms(
    density: Density,
    appearance: GlassAppearance,
) = with(density) {
    setFloatUniform("extrusion", appearance.extrusion.toPx())
    setFloatUniform("bevelWidth", appearance.bevelWidth.toPx())
    setFloatUniform("strength", appearance.strength)
    setFloatUniform("aberration", appearance.aberration)
    setFloatUniform("ior", appearance.ior.coerceIn(1.01f, 3.0f))
    setFloatUniform("lightAngle", Math.toRadians(45.0).toFloat())
    setFloatUniform("fresnelPower", 2.8f)
    setFloatUniform("rimSharpness", 4.0f)
    setFloatUniform("rimStrength", appearance.rimStrength.coerceAtLeast(0f))
    setFloatUniform("rimFloor", appearance.rimFloor.coerceIn(0f, 1f))
}

// Flattens up to MAX_GLASS_SHAPES shapes into the shader's fixed-size
// geometry uniforms using reusable [buffers]. `origin` re-bases each shape's
// scope-space center into the local space of the surface the shader is evaluated over.
internal fun RuntimeShader.setGlassGeometryUniforms(
    shapes: List<GlassBounds>,
    origin: Offset,
    surfaceWidth: Float,
    surfaceHeight: Float,
    customIdx: Int = -1,
    customSdf: GlassSdfData? = null,
    buffers: GlassUniformBuffers = GlassUniformBuffers(),
) {
    val activeCount = minOf(shapes.size, MAX_GLASS_SHAPES)
    val centers = buffers.centers
    val halfSizes = buffers.halfSizes
    val radii = buffers.radii
    val tints = buffers.tints
    val merges = buffers.merges
    centers.fill(0f)
    halfSizes.fill(0f)
    radii.fill(0f)
    tints.fill(0f)
    merges.fill(0f)
    for (i in 0 until activeCount) {
        val b = shapes[i]
        merges[i] = b.mergeRadius
        centers[i * 2] = b.center.x - origin.x
        centers[i * 2 + 1] = b.center.y - origin.y
        halfSizes[i * 2] = b.halfSize.width
        halfSizes[i * 2 + 1] = b.halfSize.height
        radii[i * 4] = b.cornerRadii.topLeft
        radii[i * 4 + 1] = b.cornerRadii.topRight
        radii[i * 4 + 2] = b.cornerRadii.bottomRight
        radii[i * 4 + 3] = b.cornerRadii.bottomLeft
        tints[i * 4] = b.tint.red
        tints[i * 4 + 1] = b.tint.green
        tints[i * 4 + 2] = b.tint.blue
        tints[i * 4 + 3] = b.tint.alpha
    }
    setFloatUniform("surfaceSize", surfaceWidth.coerceAtLeast(1f), surfaceHeight.coerceAtLeast(1f))
    setIntUniform("count", activeCount)
    setFloatUniform("centers", centers)
    setFloatUniform("halfSizes", halfSizes)
    setFloatUniform("cornerRadii", radii)
    setFloatUniform("tints", tints)
    setFloatUniform("mergeRadii", merges)

    val activeCustom = if (customIdx in 0 until activeCount && customSdf != null) customSdf else null
    if (activeCustom != null) {
        val b = shapes[customIdx]
        setIntUniform("customIdx", customIdx)
        setFloatUniform("customCenter", b.center.x - origin.x, b.center.y - origin.y)
        setFloatUniform("customHalfSize", b.halfSize.width, b.halfSize.height)
        setFloatUniform("customTexSize", activeCustom.texWidth.toFloat(), activeCustom.texHeight.toFloat())
        setFloatUniform("customPadFrac", activeCustom.padFrac)
        setFloatUniform("customRangePx", activeCustom.rangePx)
        setInputShader("customSdf", activeCustom.shader)
    } else {
        val dummy = GlassSdf.dummy
        setIntUniform("customIdx", -1)
        setFloatUniform("customCenter", 0f, 0f)
        setFloatUniform("customHalfSize", 1f, 1f)
        setFloatUniform("customTexSize", dummy.texWidth.toFloat(), dummy.texHeight.toFloat())
        setFloatUniform("customPadFrac", dummy.padFrac)
        setFloatUniform("customRangePx", dummy.rangePx)
        setInputShader("customSdf", dummy.shader)
    }
}

// How far past its shapes a glass surface can draw (the merge fillet) or
// sample (refraction clamped to maxOffset, dispersion clamped to maxAb, blur),
// in px. Synced directly with the shader's softClamp2 bounds to avoid
// over-allocating offscreen backdrop surfaces.
fun glassSampleReach(
    appearance: GlassAppearance,
    mergeRadiusPx: Float,
    blurRadiusPx: Float,
): Float {
    val bevelPx = appearance.bevelWidth.value * 3f
    val maxOffset = maxOf(bevelPx * 0.85f, 6f)
    val maxAb = maxOf(bevelPx * 0.35f, 3f)
    val effectiveRefraction = minOf(appearance.strength.coerceAtLeast(0f), maxOffset)
    val effectiveAberration = minOf(appearance.aberration.coerceAtLeast(0f), maxAb)
    return mergeRadiusPx.coerceAtLeast(0f) + effectiveRefraction + effectiveAberration + blurRadiusPx.coerceAtLeast(0f) + 2f
}

// Blurs the backdrop (unless blurRadiusPx is 0), then refracts it through the
// glass shader. A platform RenderEffect (not Compose's) so a native backdrop
// can take it as-is.
internal fun glassRenderEffect(shader: RuntimeShader, blurRadiusPx: Float): RenderEffect {
    val refraction = RenderEffect.createRuntimeShaderEffect(shader, "background")
    if (blurRadiusPx <= 0f) return refraction
    return RenderEffect.createChainEffect(
        refraction,
        RenderEffect.createBlurEffect(blurRadiusPx, blurRadiusPx, Shader.TileMode.CLAMP),
    )
}
