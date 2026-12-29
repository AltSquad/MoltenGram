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
 * Renders every registered glass shape in one pass: the shapes are merged into
 * a single smooth-union SDF (so neighbors blob together within `mergeRadius`),
 * extruded into a beveled height field, and the background is refracted through
 * that surface's normals with chromatic aberration, tinted per shape, and
 * finished with directional rim lighting.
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
    const float eps = 2.0;

    // Shape data is read straight from the uniform arrays inside each loop.
    // Don't gather it into a local struct array: AGSL passes arrays by value,
    // and copying one into every call below made the shader ~8x slower on
    // the GPU.

    // positive inside, 0 at edge, negative outside. Each quadrant uses its own
    // corner's radius (y points down, so p.y > 0 is the bottom half).
    float sdRoundedRect(float2 p, float2 halfSize, float4 radii) {
        float2 side = p.x > 0.0 ? radii.yz : radii.xw;
        float cornerRadius = p.y > 0.0 ? side.y : side.x;
        cornerRadius = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));
        float2 q = abs(p) - halfSize + cornerRadius;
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
        float h = clamp(0.5 + 0.5 * (a - b) / k, 0.0, 1.0);
        return mix(b, a, h) + k * h * (1.0 - h);
    }

    // Merged distance field across every active shape. Each shape joins the
    // union with the larger of its own merge radius and that of the shape
    // nearest this point so far, i.e. the neighbor it's being joined to, so a
    // pair blobs within whichever of the two reaches further. One shape with
    // a big radius bridges to its neighbors while theirs stay crisp elsewhere.
    float sceneSDF(float2 point) {
        float d = -1.0e5;
        float nearest = -1.0e5;
        float nearestMerge = 0.0;
        for (int i = 0; i < MAX_GLASS; i++) {
            if (i >= count) break;
            float di;
            if (i == customIdx) {
                di = sampleCustomSdf(point);
            } else {
                di = sdRoundedRect(point - centers[i], halfSizes[i], cornerRadii[i]);
            }
            float merge = mergeRadii[i];
            d = smoothUnion(d, di, max(merge, nearestMerge));
            if (di > nearest) {
                nearest = di;
                nearestMerge = merge;
            }
        }
        return d;
    }

    // sceneSDF, also blending each shape's tint into `tint` with the same
    // per-pair weight smoothUnion uses to blend distances, so the tint seam
    // tracks the geometric seam: pure per-shape tint away from other shapes,
    // smoothly mixed where they merge.
    float sceneSDFTint(float2 point, out float4 tint) {
        float d = -1.0e5;
        float nearest = -1.0e5;
        float nearestMerge = 0.0;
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
            float k = max(merge, nearestMerge);
            float h = k <= 0.0
                ? (d > di ? 1.0 : 0.0)
                : clamp(0.5 + 0.5 * (d - di) / k, 0.0, 1.0);
            tint = mix(tints[i], tint, h);
            d = smoothUnion(d, di, k);
            if (di > nearest) {
                nearest = di;
                nearestMerge = merge;
            }
        }
        return d;
    }

    float sceneHeight(float2 point) {
        float d = sceneSDF(point);
        float bw = max(bevelWidth, 1e-4);
        float t = clamp(d / bw, 0.0, 1.0);
        return extrusion * sqrt(max(1.0 - (1.0 - t) * (1.0 - t), 0.0));
    }

    float3 sceneNormal(float2 point) {
        float hL = sceneHeight(point - float2(eps, 0.0));
        float hR = sceneHeight(point + float2(eps, 0.0));
        float hD = sceneHeight(point - float2(0.0, eps));
        float hU = sceneHeight(point + float2(0.0, eps));
        return normalize(float3(hL - hR, hD - hU, 2.0 * eps));
    }

    half4 main(float2 point) {
        float4 tint;
        float d = sceneSDFTint(point, tint);
        float aa = 1.0;
        float mask = smoothstep(-aa, aa, d);
        if (mask <= 0.0) {
            return half4(0.0);
        }

        // Past the bevel (and the normal's sampling step) the surface is
        // flat: no refraction, aberration or rim, so the background just
        // shows through tinted. That's most of a big button, and it skips
        // the four SDF passes sceneNormal takes. Same output as below.
        if (d > bevelWidth + eps) {
            half3 seen = background.eval(point).rgb;
            return mix(half4(0.0), half4(mix(seen, half3(tint.rgb), tint.a), 1.0), mask);
        }

        float3 n = sceneNormal(point);

        float3 eyeDir = float3(0.0, 0.0, 1.0);
        float3 incident = float3(0.0, 0.0, -1.0);
        float eta = 1.0 / max(ior, 1.01);
        float3 refracted = refract(incident, n, eta);

        float maxOffset = max(bevelWidth * 0.85, 6.0);
        float2 offset = refracted.xy * strength;
        float offsetLen = length(offset);
        if (offsetLen > maxOffset) {
            offset *= maxOffset / offsetLen;
        }
        float maxAb = max(bevelWidth * 0.35, 3.0);
        float2 abOffset = refracted.xy * aberration;
        float abLen = length(abOffset);
        if (abLen > maxAb) {
            abOffset *= maxAb / abLen;
        }
        float2 uvMin = float2(0.5);
        float2 uvMax = max(surfaceSize - float2(0.5), uvMin);
        half r = background.eval(clamp(point + offset + abOffset, uvMin, uvMax)).r;
        half g = background.eval(clamp(point + offset, uvMin, uvMax)).g;
        half b = background.eval(clamp(point + offset - abOffset, uvMin, uvMax)).b;
        half3 refracted_color = half3(r, g, b);

        half3 tinted_color = mix(refracted_color, half3(tint.rgb), tint.a);

        // Angled, mirrored Fresnel rim lighting (0 when rimStrength == 0, branch-free for AdrenoVK AGSL).
        float fresnel = pow(max(1.0 - dot(n, eyeDir), 1e-5), fresnelPower);
        float2 lightDir = float2(cos(lightAngle), sin(lightAngle));
        float l2 = dot(n.xy, n.xy);
        float2 rimDir = l2 > 1e-8 ? n.xy * inversesqrt(l2) : float2(1.0, 0.0);
        float axis = dot(rimDir, lightDir);
        float directional = pow(max(abs(axis), 1e-5), rimSharpness);
        float rim = min(fresnel * (rimFloor + (1.0 - rimFloor) * directional) * rimStrength, 0.85);
        half3 lit = clamp(tinted_color + half3(rim) * (half3(1.0) - tinted_color), 0.0, 1.0);

        return mix(half4(0.0), half4(lit, 1.0), mask);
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
    setFloatUniform("fresnelPower", 2f)
    setFloatUniform("rimSharpness", 3f)
    setFloatUniform("rimStrength", appearance.rimStrength.coerceAtLeast(0f))
    setFloatUniform("rimFloor", appearance.rimFloor.coerceIn(0f, 1f))
}

// Flattens up to MAX_GLASS_SHAPES shapes into the shader's fixed-size
// geometry uniforms. `origin` re-bases each shape's scope-space center into
// the local space of the surface the shader is evaluated over.
internal fun RuntimeShader.setGlassGeometryUniforms(
    shapes: List<GlassBounds>,
    origin: Offset,
    surfaceWidth: Float,
    surfaceHeight: Float,
    customIdx: Int = -1,
    customSdf: GlassSdfData? = null,
) {
    val active = shapes.take(MAX_GLASS_SHAPES)
    val centers = FloatArray(MAX_GLASS_SHAPES * 2)
    val halfSizes = FloatArray(MAX_GLASS_SHAPES * 2)
    val radii = FloatArray(MAX_GLASS_SHAPES * 4)
    val tints = FloatArray(MAX_GLASS_SHAPES * 4)
    val merges = FloatArray(MAX_GLASS_SHAPES)
    active.forEachIndexed { i, b ->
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
    setIntUniform("count", active.size)
    setFloatUniform("centers", centers)
    setFloatUniform("halfSizes", halfSizes)
    setFloatUniform("cornerRadii", radii)
    setFloatUniform("tints", tints)
    setFloatUniform("mergeRadii", merges)

    val activeCustom = if (customIdx in active.indices && customSdf != null) customSdf else null
    if (activeCustom != null) {
        val b = active[customIdx]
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
// sample (refraction, aberration, blur), in px. A surface's backdrop must
// cover its shapes grown by this much to never sample past its own edge.
fun glassSampleReach(
    appearance: GlassAppearance,
    mergeRadiusPx: Float,
    blurRadiusPx: Float,
): Float = mergeRadiusPx + appearance.strength + appearance.aberration + blurRadiusPx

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
