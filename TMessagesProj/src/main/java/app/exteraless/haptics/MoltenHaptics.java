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
 * Unified haptic feedback helper for MoltenGram with Android 11-14+ semantic constants,
 * clean API-level fallbacks, and user-selectable intensity presets.
 */
public final class MoltenHaptics {

    public static final String PREFS_NAME = "molten_haptics_prefs";
    public static final String KEY_INTENSITY = "haptics_intensity";

    // Intensity presets
    public static final int INTENSITY_OFF = 0;
    public static final int INTENSITY_SUBTLE = 1;
    public static final int INTENSITY_BALANCED = 2;
    public static final int INTENSITY_EXPRESSIVE = 3;

    @IntDef({INTENSITY_OFF, INTENSITY_SUBTLE, INTENSITY_BALANCED, INTENSITY_EXPRESSIVE})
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

    private static final float SCALE_SUBTLE = 0.42f;
    private static final float SCALE_BALANCED = 0.72f;
    private static final float SCALE_EXPRESSIVE = 1.0f;

    private static volatile int cachedIntensity = -1;
    private static volatile Vibrator cachedVibrator;
    private static volatile Boolean cachedHasVibrator;

    private MoltenHaptics() {
    }

    @Intensity
    public static int getIntensity() {
        int value = cachedIntensity;
        if (value >= INTENSITY_OFF && value <= INTENSITY_EXPRESSIVE) {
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
        if (value < INTENSITY_OFF || value > INTENSITY_EXPRESSIVE) {
            value = INTENSITY_BALANCED;
        }
        cachedIntensity = value;
        return value;
    }

    public static void setIntensity(@Intensity int intensity) {
        int clamped = Math.max(INTENSITY_OFF, Math.min(INTENSITY_EXPRESSIVE, intensity));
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
            case INTENSITY_BALANCED:
            default:
                return SCALE_BALANCED;
        }
    }

    /**
     * Resolves a unified {@link HapticType} to the best {@link HapticFeedbackConstants}
     * supported on the current Android API level.
     */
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
        final int intensity = getIntensity();
        // Use scaled VibrationEffect primitives when Subtle/Expressive is selected or when no View is provided
        if (intensity != INTENSITY_BALANCED || view == null) {
            if (performPrimitive(type, getIntensityScale())) {
                return true;
            }
        }
        if (view != null) {
            try {
                return view.performHapticFeedback(resolveFeedbackConstant(type), flags);
            } catch (Throwable ignore) {
            }
        }
        return performOneShotFallback(type, getIntensityScale());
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

    private static boolean performPrimitive(@HapticType int type, float scale) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || scale <= 0f) {
            return false;
        }
        Vibrator vibrator = getVibrator();
        if (vibrator == null || !hasVibrator(vibrator)) {
            return false;
        }
        try {
            final float clamped = Math.max(0.05f, Math.min(1.0f, scale));
            VibrationEffect.Composition composition = VibrationEffect.startComposition();
            switch (type) {
                case CLOCK_TICK:
                    if (!vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        return false;
                    }
                    composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.7f);
                    break;
                case SEGMENT_FREQUENT_TICK:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, clamped * 0.65f);
                    } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.55f);
                    } else {
                        return false;
                    }
                    break;
                case TOGGLE_ON:
                    if (vibrator.areAllPrimitivesSupported(
                            VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                            VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, clamped * 0.6f)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped, 14);
                    } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped);
                    } else {
                        return false;
                    }
                    break;
                case TOGGLE_OFF:
                    if (vibrator.areAllPrimitivesSupported(
                            VibrationEffect.Composition.PRIMITIVE_QUICK_FALL,
                            VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_FALL, clamped * 0.55f)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.7f, 12);
                    } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.75f);
                    } else {
                        return false;
                    }
                    break;
                case CONFIRM:
                    if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped * 0.85f)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped, 50);
                    } else {
                        return false;
                    }
                    break;
                case REJECT:
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            && vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_THUD)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, clamped)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, clamped * 0.85f, 45);
                    } else if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped, 35)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped * 0.8f, 35);
                    } else {
                        return false;
                    }
                    break;
                case GESTURE_START:
                    if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, clamped * 0.8f);
                    } else {
                        return false;
                    }
                    break;
                case GESTURE_END:
                    if (vibrator.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                        composition.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, clamped * 0.65f);
                    } else {
                        return false;
                    }
                    break;
                default:
                    return false;
            }
            vibrateEffect(vibrator, composition.compose());
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static boolean performOneShotFallback(@HapticType int type, float scale) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || scale <= 0f) {
            return false;
        }
        Vibrator vibrator = getVibrator();
        if (vibrator == null || !hasVibrator(vibrator)) {
            return false;
        }
        try {
            long durationMs;
            switch (type) {
                case SEGMENT_FREQUENT_TICK:
                    durationMs = 6L;
                    break;
                case CLOCK_TICK:
                case GESTURE_END:
                    durationMs = 10L;
                    break;
                case TOGGLE_OFF:
                case GESTURE_START:
                    durationMs = 14L;
                    break;
                case TOGGLE_ON:
                case CONFIRM:
                    durationMs = 18L;
                    break;
                case REJECT:
                    durationMs = 30L;
                    break;
                default:
                    durationMs = 12L;
                    break;
            }
            int amplitude = vibrator.hasAmplitudeControl()
                    ? Math.max(1, Math.min(255, Math.round(scale * 220f)))
                    : VibrationEffect.DEFAULT_AMPLITUDE;
            vibrateEffect(vibrator, VibrationEffect.createOneShot(durationMs, amplitude));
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
