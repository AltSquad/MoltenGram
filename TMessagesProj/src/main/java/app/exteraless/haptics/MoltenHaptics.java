package app.exteraless.haptics;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.annotation.IntDef;
import androidx.annotation.Nullable;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.ApplicationLoader;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Unified haptic feedback helper for MoltenGram with real amplitude and duration scaling
 * across 5 user-selectable levels (Off / 25% / 50% / 75% / 100%).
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

    private static final float SCALE_SUBTLE = 0.25f;
    private static final float SCALE_BALANCED = 0.55f;
    private static final float SCALE_EXPRESSIVE = 0.80f;
    private static final float SCALE_MAX = 1.00f;

    private static volatile int cachedIntensity = -1;
    private static volatile Vibrator cachedVibrator;
    private static volatile Boolean cachedHasVibrator;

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

    /**
     * Scales an amplitude array (0..255) by the current user-selected intensity.
     * Non-zero entries stay at least 18 so linear motors still actuate cleanly at 25%.
     */
    public static int[] scaleAmplitudes(int[] amplitudes) {
        float scale = getIntensityScale();
        int[] out = new int[amplitudes.length];
        for (int i = 0; i < amplitudes.length; i++) {
            int a = amplitudes[i];
            if (a <= 0 || scale <= 0f) {
                out[i] = 0;
            } else {
                // Boost slightly above 0.55x so 75%/100% feel noticeably stronger than default
                float factor = scale / SCALE_BALANCED;
                int scaled = Math.round(a * factor);
                out[i] = Math.max(18, Math.min(255, scaled));
            }
        }
        return out;
    }

    /**
     * Scales vibration pulse durations (even indices in waveform or single-shot timings)
     * so devices with narrow amplitude curves still produce unmistakable strength steps.
     */
    public static long[] scaleTimings(long[] timings) {
        float scale = getIntensityScale();
        long[] out = new long[timings.length];
        float durFactor = 0.55f + 0.90f * scale; // 0.77x at 25%, 1.05x at 50%, 1.27x at 75%, 1.45x at 100%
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

    /**
     * Drives the vibrator directly with explicit amplitude (1..255) and duration scaling.
     * Unlike View.performHapticFeedback or vendor-clamped Composition primitives, this produces
     * a real, linear physical difference across all 4 active levels on X-axis linear motors.
     */
    private static boolean performScaledEffect(@HapticType int type, float scale) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || scale <= 0f) {
            return false;
        }
        Vibrator vibrator = getVibrator();
        if (vibrator == null || !hasVibrator(vibrator)) {
            return false;
        }
        try {
            boolean ampCtrl = vibrator.hasAmplitudeControl();
            float clamped = Math.max(0.15f, Math.min(1.0f, scale));
            // Perceptual amplitude curve: 25% -> 46, 55% -> 118, 80% -> 192, 100% -> 255
            int baseAmp = ampCtrl
                    ? Math.max(20, Math.min(255, Math.round(28f + 227f * clamped * clamped * 0.45f + 227f * clamped * 0.55f)))
                    : VibrationEffect.DEFAULT_AMPLITUDE;
            float durScale = 0.50f + 0.90f * clamped; // 0.72x .. 1.40x

            VibrationEffect effect;
            switch (type) {
                case SEGMENT_FREQUENT_TICK: {
                    long d = Math.max(4L, Math.round(8f * durScale));
                    int a = ampCtrl ? Math.max(18, Math.round(baseAmp * 0.78f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case CLOCK_TICK:
                case GESTURE_END: {
                    long d = Math.max(5L, Math.round(11f * durScale));
                    int a = ampCtrl ? Math.max(22, Math.round(baseAmp * 0.88f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case GESTURE_START: {
                    long d = Math.max(6L, Math.round(14f * durScale));
                    effect = VibrationEffect.createOneShot(d, baseAmp);
                    break;
                }
                case TOGGLE_OFF: {
                    long d = Math.max(6L, Math.round(13f * durScale));
                    int a = ampCtrl ? Math.max(20, Math.round(baseAmp * 0.85f)) : VibrationEffect.DEFAULT_AMPLITUDE;
                    effect = VibrationEffect.createOneShot(d, a);
                    break;
                }
                case TOGGLE_ON:
                case CONFIRM: {
                    long d1 = Math.max(6L, Math.round(13f * durScale));
                    long d2 = Math.max(7L, Math.round(17f * durScale));
                    if (ampCtrl) {
                        int a1 = Math.max(20, Math.round(baseAmp * 0.75f));
                        effect = VibrationEffect.createWaveform(new long[]{0, d1, 24, d2}, new int[]{0, a1, 0, baseAmp}, -1);
                    } else {
                        effect = VibrationEffect.createWaveform(new long[]{0, d1, 24, d2}, -1);
                    }
                    break;
                }
                case REJECT: {
                    long d = Math.max(10L, Math.round(20f * durScale));
                    if (ampCtrl) {
                        int a2 = Math.max(20, Math.round(baseAmp * 0.85f));
                        effect = VibrationEffect.createWaveform(new long[]{0, d, 32, d}, new int[]{0, baseAmp, 0, a2}, -1);
                    } else {
                        effect = VibrationEffect.createWaveform(new long[]{0, d, 32, d}, -1);
                    }
                    break;
                }
                default: {
                    long d = Math.max(5L, Math.round(12f * durScale));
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
            v = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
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
}
