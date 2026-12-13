package app.exteraless.settings;

import android.content.Context;
import android.text.TextUtils;
import android.graphics.Canvas;
import android.graphics.Path;
import android.view.HapticFeedbackConstants;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.exteraless.icons.IconPacksConfig;
import app.exteraless.icons.IconShapeHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

public class AboutHeaderCell extends LinearLayout {

    public static final int LOGO_BACKGROUND = 0xFFE83030;

    private Path shapePath;
    private final ImageView logo;
    private final TextView title;
    private final TextView version;
    private boolean checkingUpdates;

    private Path shapePath() {
        if (shapePath == null) {
            shapePath = IconShapeHelper.getFinalIconShapePath(72, 72, 18);
        }
        return shapePath;
    }

    public AboutHeaderCell(Context context) {
        super(context);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);

        logo = new ImageView(context) {
            @Override
            public void draw(Canvas canvas) {
                canvas.save();
                canvas.clipPath(shapePath());
                super.draw(canvas);
                canvas.restore();
            }
        };
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setOnLongClickListener(v -> {
            IconPacksConfig.toggleSystemIconShape();
            IconShapeHelper.invalidate();
            shapePath = null;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            v.invalidate();
            return true;
        });
        addView(logo, LayoutHelper.createLinear(72, 72,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 40, 0, 0));

        title = new TextView(context);
        title.setTypeface(AndroidUtilities.headerTypeface());
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setText(LocaleController.getString(R.string.OpenExtera));
        addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL, 50, 16, 50, 0));

        version = new TextView(context);
        version.setTypeface(AndroidUtilities.bold());
        version.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        version.setGravity(Gravity.CENTER);
        version.setLineSpacing(AndroidUtilities.dp(2), 1f);
        version.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(4),
                AndroidUtilities.dp(12), AndroidUtilities.dp(4));
        version.setText(buildVersionString());
        addView(version, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL, 48, 0, 48, 20));

        updateThemeColors();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateThemeColors();
    }

    public void updateThemeColors() {
        logo.setImageResource(Theme.isCurrentThemeDark()
                ? R.drawable.moltengram_light_icon_background
                : R.drawable.moltengram_icon_background);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        version.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        version.setBackground(Theme.createRadSelectorDrawable(
                Theme.getColor(Theme.key_listSelector), AndroidUtilities.dp(14), AndroidUtilities.dp(14)));
    }

    public void setOnLogoClickListener(OnClickListener listener) {
        logo.setOnClickListener(listener);
    }

    public void setOnVersionClickListener(OnClickListener listener) {
        version.setOnClickListener(listener);
    }

    public void setCheckingUpdates(boolean checking) {
        if (checkingUpdates == checking) {
            return;
        }
        checkingUpdates = checking;
        if (checking) {
            version.setText(buildVersionString() + "\n" + LocaleController.getString(R.string.OpenExteraUpdatesChecking));
        } else {
            version.setText(buildVersionString());
        }
    }

    public static String buildVersionString() {
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(BuildVars.BUILD_CODENAME)) {
            sb.append(BuildVars.BUILD_CODENAME).append(" · ");
        }
        sb.append(BuildVars.BUILD_VERSION_STRING);
        if (!TextUtils.isEmpty(BuildVars.BUILD_CHANNEL)) {
            sb.append(" · ").append(BuildVars.BUILD_CHANNEL);
        }
        return sb.toString();
    }
}
