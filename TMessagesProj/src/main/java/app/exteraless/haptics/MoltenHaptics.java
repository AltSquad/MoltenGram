package app.exteraless.haptics;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.ApplicationLoader;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Unified haptic feedback helper for MoltenGram with hardware primitive composition
 * (API 31+) and amplitude/duration scaling fallback across 4 active levels (25% / 50% / 75% / 100%).
 */
public final class MoltenHaptics {

    public static final String PREFS_NAME = "molten_haptics_prefs";
    public static final String KEY_INTENSITY = "haptics_intensity";

    // Intensity levels (0..4)
    public static final int INTENSITY_OFF = 0;
    public static final int INTENSITY_SUBTLE = 1;
    public static final int INTENSITY_BALANCED = 2;
    public static final int INTENSITY_EXPRESSIVE = 3;
    public static final int INTENSITY_MAX = 4;

    @IntDef({INTENSITY_OFF, INTENSITY_SUBTLE, INTENSITY_BALANCED, INTENSITY_EXPRESSIVE, INTENSITY_MAX})
    @Retention(RetentionPolicy.SOURCE)
    public @interface Intensity {
    }

    // Unified semantic haptic types
    public static final int CLOCK_TICK = 1;
    public static final int SEGMENT_FREQUENT_TICK = 2;
    public static final int TOGGLE_ON = 3;
    public static final int TOGGLE_OFF = 4;
    public static final int CONFIRM = 5;
    public static final int REJECT = 6;
    public static final int GESTURE_START = 7;
    public static final int GESTURE_END = 8;

    @IntDef({
            CLOCK_TICK,
            SEGMENT_FREQUENT_TICK,
            TOGGLE_ON,
            TOGGLE_OFF,
            CONFIRM,
            REJECT,
            GESTURE_START,
            GESTURE_END
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface HapticType {
    }

    // Wide perceptual curve so each step feels clearly distinct on X-axis LRAs
    private static final float SCALE_SUBTLE = 0.16f;
    private static final float SCALE_BALANCED = 0.44f;
    private static final float SCALE_EXPRESSIVE = 0.74f;
    private static final float SCALE_MAX = 1.00f;

    private static volatile int cachedIntensity = -1;
    private static volatile Vibrator cachedVibrator;
    private static volatile Boolean cachedHasVibrator;
    private static volatile Boolean cachedPrimitivesSupported;

    private MoltenHaptics() {
    }

    @Intensity
    public static int getIntensity() {
        int value = cachedIntensity;
        if (value >= INTENSITY_OFF && value <= INTENSITY_MAX) {
            return value;
        }
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return INTENSITY_BALANCED;
        }
        try {
            SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            value = prefs.getInt(KEY_INTENSITY, INTENSITY_BALANCED);
        } catch (Throwable ignore) {
            value = INTENSITY_BALANCED;
        }
        if (value < INTENSITY_OFF || value > INTENSITY_MAX) {
            value = INTENSITY_BALANCED;
        }
        cachedIntensity = value;
        return value;
    }

    public static void setIntensity(@Intensity int intensity) {
        int clamped = Math.max(INTENSITY_OFF, Math.min(INTENSITY_MAX, intensity));
        cachedIntensity = clamped;
        Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putInt(KEY_INTENSITY, clamped)
                        .apply();
            } catch (Throwable ignore) {
            }
        }
    }

    public static boolean isEnabled() {
        return ExteraConfig.getInAppVibration() && getIntensity() != INTENSITY_OFF;
    }

    public static float getIntensityScale() {
        switch (getIntensity()) {
            case INTENSITY_OFF:
                return 0f;
            case INTENSITY_SUBTLE:
                return SCALE_SUBTLE;
            case INTENSITY_EXPRESSIVE:
                return SCALE_EXPRESSIVE;
            case INTENSITY_MAX:
                return SCALE_MAX;
            case INTENSITY_BALANCED:
            default:
                return SCALE_BALANCED;
        }
    }

    public static int scaleAmplitude(int baseAmplitude) {
        float scale = getIntensityScale();
        if (baseAmplitude <= 0 || scale <= 0f) {
            return 0;
        }
        int scaled = Math.round(baseAmplitude * scale);
        return Math.max(16, Math.min(255, scaled));
    }

    public static long scaleDuration(long baseDurationMs) {
        float scale = getIntensityScale();
        if (baseDurationMs <= 0 || scale <= 0f) {
            return 0L;
        }
        float durFactor = 0.55f + 0.90f * scale;
        return Math.max(3L, Math.round(baseDurationMs * durFactor));
    }

    /**
     * Scales an amplitude array (0..255) by the current user-selected intensity.
     */
    public static int[] scaleAmplitudes(int[] amplitudes) {
        float scale = getIntensityScale();
        int[] out = new int[amplitudes.length];
        for (int i = 0; i < amplitudes.length; i++) {
            int a = amplitudes[i];
            if (a <= 0 || scale <= 0f) {
                out[i] = 0;
            } else {
                float factor = scale / SCALE_BALANCED;
                int scaled = Math.round(a * factor);
                out[i] = Math.max(16, Math.min(255, scaled));
            }
        }
        return out;
    }

    /**
     * Scales vibration pulse durations (even indices in waveform or single-shot timings).
     */
    public static long[] scaleTimings(long[] timings) {
        float scale = getIntensityScale();
        long[] out = new long[timings.length];
        float durFactor = 0.55f + 0.90f * scale;
        for (int i = 0; i < timings.length; i++) {
            long t = timings[i];
            if (t <= 0) {
                out[i] = 0;
            } else if (timings.length == 1 || (i % 2 == 0)) {
                out[i] = Math.max(3L, Math.round(t * durFactor));
            } else {
                out[i] = t;
            }
        }
        return out;
    }

    public static int resolveFeedbackConstant(@HapticType int type) {
        switch (type) {
            case CLOCK_TICK:
                return HapticFeedbackConstants.CLOCK_TICK;
            case SEGMENT_FREQUENT_TICK:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    return HapticFeedbackConstants.SEGMENT_FREQUENT_TICK;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    return HapticFeedbackConstants.TEXT_HANDLE_MOVE;
                }
                return HapticFeedbackConstants.CLOCK_TICK;
            case TOGGLE_ON:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    return HapticFeedbackConstants.TOGGLE_ON;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return HapticFeedbackConstants.CONFIRM;
                }
                return HapticFeedbackConstants.VIRTUAL_KEY;
            case TOGGLE_OFF:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    return HapticFeedbackConstants.TOGGLE_OFF;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    return HapticFeedbackConstants.VIRTUAL_KEY_RELEASE;
                }
                return HapticFeedbackConstants.CLOCK_TICK;
            case CONFIRM:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return HapticFeedbackConstants.CONFIRM;
                }
                return HapticFeedbackConstants.VIRTUAL_KEY;
            case REJECT:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return HapticFeedbackConstants.REJECT;
                }
                return HapticFeedbackConstants.LONG_PRESS;
            case GESTURE_START:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return HapticFeedbackConstants.GESTURE_START;
                }
                return HapticFeedbackConstants.VIRTUAL_KEY;
            case GESTURE_END:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    return HapticFeedbackConstants.GESTURE_END;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    return HapticFeedbackConstants.VIRTUAL_KEY_RELEASE;
                }
                return HapticFeedbackConstants.CLOCK_TICK;
            default:
                return HapticFeedbackConstants.CLOCK_TICK;
        }
    }

    @HapticType
    private static int mapFeedbackConstant(int feedbackConstant) {
        if (feedbackConstant == HapticFeedbackConstants.LONG_PRESS) {
            return GESTURE_START;
        }
        if (feedbackConstant == HapticFeedbackConstants.CLOCK_TICK) {
            return SEGMENT_FREQUENT_TICK;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            if (feedbackConstant == HapticFeedbackConstants.TEXT_HANDLE_MOVE) {
                return SEGMENT_FREQUENT_TICK;
            }
            if (feedbackConstant == HapticFeedbackConstants.VIRTUAL_KEY_RELEASE) {
                return TOGGLE_OFF;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (feedbackConstant == HapticFeedbackConstants.CONFIRM) {
                return CONFIRM;
            }
            if (feedbackConstant == HapticFeedbackConstants.REJECT) {
                return REJECT;
            }
            if (feedbackConstant == HapticFeedbackConstants.GESTURE_START) {
                return GESTURE_START;
            }
            if (feedbackConstant == HapticFeedbackConstants.GESTURE_END) {
                return GESTURE_END;
            }
        }
        return CLOCK_TICK;
    }

    public static boolean performFromConstant(@Nullable View view, int feedbackConstant) {
        return perform(view, mapFeedbackConstant(feedbackConstant), HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
    }

    public static boolean performFromConstant(@Nullable View view, int feedbackConstant, int flags) {
        return perform(view, mapFeedbackConstant(feedbackConstant), flags);
    }

    public static boolean perform(@Nullable View view, @HapticType int type) {
        return perform(view, type, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
    }

    public static boolean perform(@Nullable View view, @HapticType int type, int flags) {
        if (!isEnabled()) {
            return false;
        }
        float scale = getIntensityScale();
        if (performScaledEffect(type, scale)) {
            return true;
        }
        if (view != null) {
            try {
                return view.performHapticFeedback(resolveFeedbackConstant(type), flags);
            } catch (Throwable ignore) {
            }
        }
        return false;
    }

    /**
     * Fires a crisp single preview click at the current intensity when adjusting the settings slider.
     */
    public static boolean preview(@Nullable View view) {
        if (!isEnabled()) {
            return false;
        }
        float scale = getIntensityScale();
        if (scale <= 0f) {
            return false;
        }
        Vibrator vibrator = getVibrator();
        if (vibrator != null && hasVibrator(vibrator)) {
            try {
                if (hasHardwarePrimitives(vibrator) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    VibrationEffect effect = VibrationEffect.startComposition()
                            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clampPrimitiveScale(scale))
                            .compose();
                    vibrateEffect(vibrator, effect);
                    return true;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    boolean ampCtrl = vibrator.hasAmplitudeControl();
                    int amp = ampCtrl ? computeFallbackAmplitude(scale) : VibrationEffect.DEFAULT_AMPLITUDE;
                    long dur = Math.max(6L, Math.round(14f * (0.55f + 1.35f * scale)));
                    vibrateEffect(vibrator, VibrationEffect.createOneShot(dur, amp));
                    return true;
                }
            } catch (Throwable ignore) {
            }
        }
        return confirm(view);
    }

    public static boolean tick(@Nullable View view) {
        return perform(view, CLOCK_TICK);
    }

    public static boolean segmentTick(@Nullable View view) {
        return perform(view, SEGMENT_FREQUENT_TICK);
    }

    public static boolean toggle(@Nullable View view, boolean checked) {
        return perform(view, checked ? TOGGLE_ON : TOGGLE_OFF);
    }

    public static boolean toggleOn(@Nullable View view) {
        return perform(view, TOGGLE_ON);
    }

    public static boolean toggleOff(@Nullable View view) {
        return perform(view, TOGGLE_OFF);
    }

    public static boolean confirm(@Nullable View view) {
        return perform(view, CONFIRM);
    }

    public static boolean reject(@Nullable View view) {
        return perform(view, REJECT);
    }

    public static boolean gestureStart(@Nullable View view) {
        return perform(view, GESTURE_START);
    }

    public static boolean gestureEnd(@Nullable View view) {
        return perform(view, GESTURE_END);
    }

    private static float clampPrimitiveScale(float scale) {
        return Math.max(0.08f, Math.min(1.0f, scale));
    }

    private static int computeFallbackAmplitude(float scale) {
        float clamped = Math.max(0.10f, Math.min(1.0f, scale));
        return Math.max(18, Math.min(255, Math.round(255f * clamped)));
    }

    private static boolean performScaledEffect(@HapticType int type, float scale) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || scale <= 0f) {
            return false;
        }
        Vibrator vibrator = getVibrator();
        if (vibrator == null || !hasVibrator(vibrator)) {
            return false;
        }
        try {
            // Path 1: API 31+ hardware DSP primitives (Nothing Phone, Pixel, modern Qualcomm/Awinic LRAs)
            if (hasHardwarePrimitives(vibrator) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibrationEffect.Composition comp = VibrationEffect.startComposition();
                switch (type) {
                    case SEGMENT_FREQUENT_TICK:
                        comp.addPrimitive(
                                scale >= 0.90f
                                        ? VibrationEffect.Composition.PRIMITIVE_TICK
                                        : VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                                clampPrimitiveScale(scale * 0.85f)
                        );
                        break;
                    case CLOCK_TICK:
                    case GESTURE_END:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                clampPrimitiveScale(scale)
                        );
                        break;
                    case TOGGLE_OFF:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                clampPrimitiveScale(scale * 0.90f)
                        );
                        break;
                    case GESTURE_START:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_CLICK,
                                clampPrimitiveScale(scale * 0.92f)
                        );
                        break;
                    case TOGGLE_ON:
                    case CONFIRM:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                clampPrimitiveScale(scale * 0.70f)
                        );
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_CLICK,
                                clampPrimitiveScale(scale),
                                22
                        );
                        break;
                    case REJECT:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_CLICK,
                                clampPrimitiveScale(scale)
                        );
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_CLICK,
                                clampPrimitiveScale(scale * 0.85f),
                                34
                        );
                        break;
                    default:
                        comp.addPrimitive(
                                VibrationEffect.Composition.PRIMITIVE_TICK,
                                clampPrimitiveScale(scale)
                        );
                        break;
                }
                vibrateEffect(vibrator, comp.compose());
                return true;
            }

            // Path 2: Fallback with wide amplitude + duration scaling
            boolean ampCtrl = vibrator.hasAmplitudeControl();
            float clamped = Math.max(0.10f, Math.min(1.0f, scale));
            int baseAmp = ampCtrl ? computeFallbackAmplitude(clamped) : VibrationEffect.DEFAULT_AMPLITUDE;
            float durScale = 0.55f + 1.35f * clamped; // 0.77x .. 1.90x

            VibrationEffect effect;
            switch (type) {
                case SEGMENT_FREQUENT_TICK: {
                    long d = Math.max(4L, Math.round(7f * durScale));
                    int a = ampCtrl ? Math.max(16, Math.round(baseAmp * 0.80f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case CLOCK_TICK:
                case GESTURE_END: {
                    long d = Math.max(5L, Math.round(10f * durScale));
                    int a = ampCtrl ? Math.max(18, Math.round(baseAmp * 0.90f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case GESTURE_START: {
                    long d = Math.max(6L, Math.round(14f * durScale));
                    effect = VibrationEffect.createOneShot(d, baseAmp);
                    break;
                }
                case TOGGLE_OFF: {
                    long d = Math.max(6L, Math.round(12f * durScale));
                    int a = ampCtrl ? Math.max(18, Math.round(baseAmp * 0.85f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case TOGGLE_ON:
                case CONFIRM: {
                    long d1 = Math.max(6L, Math.round(12f * durScale));
                    long d2 = Math.max(7L, Math.round(16f * durScale));
                    if (ampCtrl) {
                        int a1 = Math.max(18, Math.round(baseAmp * 0.75f));
                        effect = VibrationEffect.createWaveform(new long[]{0, d1, 24, d2}, new int[]{0, a1, 0, baseAmp}, -1);
                    } else {
                        effect = VibrationEffect.createWaveform(new long[]{0, d1, 24, d2}, -1);
                    }
                    break;
                }
                case REJECT: {
                    long d = Math.max(10L, Math.round(18f * durScale));
                    if (ampCtrl) {
                        int a2 = Math.max(18, Math.round(baseAmp * 0.85f));
                        effect = VibrationEffect.createWaveform(new long[]{0, d, 32, d}, new int[]{0, baseAmp, 0, a2}, -1);
                    } else {
                        effect = VibrationEffect.createWaveform(new long[]{0, d, 32, d}, -1);
                    }
                    break;
                }
                default: {
                    long d = Math.max(5L, Math.round(11f * durScale));
                    effect = VibrationEffect.createOneShot(d, baseAmp);
                    break;
                }
            }
            vibrateEffect(vibrator, effect);
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static void vibrateEffect(Vibrator vibrator, VibrationEffect effect) {
        try {
            vibrator.cancel();
        } catch (Throwable ignore) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(
                    effect,
                    new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .build()
            );
        }
    }

    @Nullable
    private static Vibrator getVibrator() {
        Vibrator v = cachedVibrator;
        if (v != null) {
            return v;
        }
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return null;
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                VibratorManager manager = (VibratorManager) context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
                if (manager != null) {
                    v = manager.getDefaultVibrator();
                }
            }
            if (v == null) {
                v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            cachedVibrator = v;
            return v;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private static boolean hasVibrator(Vibrator vibrator) {
        Boolean cached = cachedHasVibrator;
        if (cached != null) {
            return cached;
        }
        boolean has;
        try {
            has = vibrator.hasVibrator();
        } catch (Throwable ignore) {
            has = false;
        }
        cachedHasVibrator = has;
        return has;
    }

    private static boolean hasHardwarePrimitives(Vibrator vibrator) {
        Boolean cached = cachedPrimitivesSupported;
        if (cached != null) {
            return cached;
        }
        boolean supported = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                supported = vibrator.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        VibrationEffect.Composition.PRIMITIVE_CLICK
                );
            } catch (Throwable ignore) {
                supported = false;
            }
        }
        cachedPrimitivesSupported = supported;
        return supported;
    }
}
