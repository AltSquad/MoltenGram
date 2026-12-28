/*
 * This is the source code of Solegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */

package app.exteraless.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.BackDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.FragmentSearchField;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.ui.Components.blur3.ViewGroupPartRenderer;
import org.telegram.ui.Components.blur3.capture.IBlur3Capture;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.ui.Components.chat.ViewPositionWatcher;

import java.util.ArrayList;

/**
 * Glass preview for the settings page: the top of a Telegram screen built from Telegram's own views —
 * a glass ActionBar (round back button, title, buttons) and the glass search field — over a chat
 * list that can be scrolled underneath. The glass is drawn by the same pipeline as in the app,
 * so every setting looks here exactly as it will look on the real screens.
 */
@SuppressLint("ViewConstructor")
public class SolegramGlassPreview extends FrameLayout {

    public static final int HEIGHT_DP = 204;
    private static final float CORNER_RADIUS_DP = 22f;
    private final int headerBottomPx;

    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF borderRect = new RectF();

    private final RecyclerListView listView;
    private final LinearLayoutManager layoutManager;
    private final ActionBar actionBar;
    private final FragmentSearchField searchField;
    private final ViewPositionWatcher positionWatcher;
    private final GlassSourceColor sourceColor = new GlassSourceColor();
    private final GlassSourceColor transparentSourceColor = new GlassSourceColor();
    private final GlassSourceRenderNode sourceGlass;
    private final ComposePreviewRenderer composeRenderer;
    private boolean composeModeActive;
    private DownscaleScrollableNoiseSuppressor noiseSuppressor;
    private final IBlur3Capture capture;
    private final ArrayList<RectF> blurPositions = new ArrayList<>();
    private final RectF blurPositionHeader = new RectF();

    private static final BlurredBackgroundColorProvider TRANSPARENT_COLOR_PROVIDER = new BlurredBackgroundColorProvider() {
        @Override
        public int getShadowColor() {
            return 0;
        }

        @Override
        public int getBackgroundColor() {
            return 0;
        }

        @Override
        public int getStrokeColorTop() {
            return 0;
        }

        @Override
        public int getStrokeColorBottom() {
            return 0;
        }

        @Override
        public int getStrokeColorFull() {
            return 0;
        }

        @Override
        public int getOutlineShadowColor() {
            return 0;
        }

        @Override
        public int getOutlineColor() {
            return 0;
        }

        @Override
        public float getOutlineWidth() {
            return 0f;
        }
    };

    {
        blurPositions.add(blurPositionHeader);
    }

    public SolegramGlassPreview(Context context) {
        super(context);
        setClipChildren(true);
        setElevation(0f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), AndroidUtilities.dpf2(CORNER_RADIUS_DP));
                }
            });
            setClipToOutline(true);
        }
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(AndroidUtilities.dpf2(1f));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sourceGlass = new GlassSourceRenderNode(null);
            noiseSuppressor = new DownscaleScrollableNoiseSuppressor();
        } else {
            sourceGlass = null;
        }
        composeRenderer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                ? new ComposePreviewRenderer()
                : null;
        transparentSourceColor.setColor(Color.TRANSPARENT);

        final int actionBarTopPx = dp(6);
        final int actionBarHeightPx = ActionBar.getCurrentActionBarHeight();
        final int searchFieldTopPx = actionBarTopPx + actionBarHeightPx + dp(2);
        headerBottomPx = searchFieldTopPx + dp(48);

        listView = new RecyclerListView(context);
        listView.setLayoutManager(layoutManager = new LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false));
        listView.setVerticalScrollBarEnabled(false);
        listView.setOverScrollMode(OVER_SCROLL_NEVER);
        listView.setClipToPadding(false);
        // Start rows cleanly below the header & search bar; scrolling glides avatars under the glass.
        listView.setPadding(0, headerBottomPx + dp(4), 0, dp(8));
        listView.setAdapter(new RowsAdapter());
        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && noiseSuppressor != null) {
                    noiseSuppressor.onScrolled(dx, dy);
                }
                invalidateGlass();
            }
        });
        addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        capture = new ViewGroupPartRenderer(listView, this, listView::drawChild);

        positionWatcher = new ViewPositionWatcher(this);

        actionBar = new ActionBar(context);
        actionBar.setOccupyStatusBar(false);
        actionBar.setAddToContainer(false);
        actionBar.setCastShadows(false);
        actionBar.setElevation(0f);
        actionBar.setBackButtonDrawable(new BackDrawable(false));
        actionBar.setTitle("MoltenGram");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                // a preview: the buttons only show their press feedback
            }
        });
        final ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(1, R.drawable.outline_header_search);
        menu.addItem(2, R.drawable.ic_ab_other);
        addView(actionBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP, 0, 6, 0, 0));

        searchField = new FragmentSearchField(context, null);
        searchField.setElevation(0f);
        searchField.setPadding(dp(4), dp(4), dp(4), dp(4)); // as on the chats screen: a 40dp pill in a 48dp field
        searchField.setHintText(LocaleController.getString(R.string.Search), false);
        searchField.editText.setFocusable(false);
        searchField.editText.setFocusableInTouchMode(false);
        searchField.editText.setCursorVisible(false);
        final FrameLayout.LayoutParams searchLp = LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.TOP, 7, 0, 7, 0);
        searchLp.topMargin = searchFieldTopPx;
        addView(searchField, searchLp);

        setupGlass();
        updateColors();
    }

    private BlurredBackgroundDrawableViewFactory factory() {
        final BlurredBackgroundDrawableViewFactory factory;
        if (sourceGlass != null) {
            factory = new BlurredBackgroundDrawableViewFactory(sourceGlass);
            factory.setLiquidGlassEffectAllowed(true);
        } else {
            factory = new BlurredBackgroundDrawableViewFactory(sourceColor);
        }
        factory.setSourceRootView(positionWatcher, this);
        return factory;
    }

    /** (Re)creates the glass of the header and the search field with the current glass settings. */
    private void setupGlass() {
        positionWatcher.unsubscribe(actionBar);
        positionWatcher.unsubscribe(searchField);
        final boolean nextCompose = LiquidGlassConfig.isMaterialGlassComposeEnabled() && composeRenderer != null;
        composeModeActive = nextCompose;
        syncedComposeMode = nextCompose;
        if (nextCompose) {
            final BlurredBackgroundDrawableViewFactory clearFactory = new BlurredBackgroundDrawableViewFactory(transparentSourceColor);
            clearFactory.setLiquidGlassEffectAllowed(false);
            clearFactory.setSourceRootView(positionWatcher, this);
            actionBar.setupGlass(clearFactory, TRANSPARENT_COLOR_PROVIDER);
            actionBar.setDrawGlassMiddlePill(false);
            searchField.setupBlurredBackground(clearFactory.create(searchField, TRANSPARENT_COLOR_PROVIDER));
            searchField.setBlurredBackgroundVisibility(1f);
            setInlineComposeHostsHidden(true);
            composeRenderer.markDirty(true);
        } else {
            setInlineComposeHostsHidden(false);
            actionBar.setDrawGlassMiddlePill(true);
            final BlurredBackgroundDrawableViewFactory factory = factory();
            actionBar.setupGlass(factory, BlurredBackgroundProviderImpl.topPanelChatActivity(null));
            searchField.setupBlurredBackground(factory.create(searchField, BlurredBackgroundProviderImpl.topPanel(null)));
            searchField.setBlurredBackgroundVisibility(1f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // the blur radius under the glass is fixed when the suppressor is made
                noiseSuppressor = new DownscaleScrollableNoiseSuppressor();
            }
        }
        actionBar.invalidate();
        searchField.invalidate();
        invalidateGlass();
    }

    private void setInlineComposeHostsHidden(boolean hidden) {
        final View searchCompose = searchField.findViewWithTag(MaterialGlassSearchHost.TAG);
        if (searchCompose != null) {
            final int target = hidden ? View.GONE : View.VISIBLE;
            if (searchCompose.getVisibility() != target) {
                searchCompose.setVisibility(target);
            }
        }
        for (int i = 0; i < actionBar.getChildCount(); i++) {
            final View child = actionBar.getChildAt(i);
            if (child != actionBar.menu && child instanceof ViewGroup && ((ViewGroup) child).getChildCount() > 0) {
                final View nested = ((ViewGroup) child).getChildAt(0);
                if ("androidx.compose.ui.platform.ComposeView".equals(nested.getClass().getName())) {
                    final int target = hidden ? View.INVISIBLE : View.VISIBLE;
                    if (child.getVisibility() != target) {
                        child.setVisibility(target);
                    }
                }
            }
        }
    }

    private final Runnable rebuild = this::setupGlass;

    /** The settings page calls this while sliders move; rebuilding is coalesced to one per frame. */
    public void refresh() {
        final boolean composeNow = LiquidGlassConfig.isMaterialGlassComposeEnabled() && composeRenderer != null;
        if (composeNow && composeModeActive) {
            composeRenderer.markDirty(false);
            updateColors();
            invalidate();
            return;
        }
        removeCallbacks(rebuild);
        postOnAnimation(rebuild);
        updateColors();
    }

    private void updateColors() {
        final int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
        setBackgroundColor(bg);
        sourceColor.setColor(bg);
        int fgColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        if (composeModeActive) {
            final int tintColor = SolegramGlass.tintColor(null);
            if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                final int pillRgb = computeMaterialGlassRgb(bg);
                final float fgAlpha = LiquidGlassConfig.materialGlassTintAlpha();
                final int effective = ColorUtils.blendARGB(bg | 0xFF000000, pillRgb, fgAlpha);
                fgColor = ColorUtils.calculateLuminance(effective) > 0.40 ? 0xFF141416 : 0xFFFFFFFF;
            }
        }
        actionBar.setTitleColor(fgColor);
        actionBar.setItemsColor(fgColor, false);
        actionBar.setItemsBackgroundColor(Theme.getColor(Theme.key_listSelector), false);
        searchField.updateColors();
        listView.invalidateViews();
    }

    private static int computeMaterialGlassRgb(int bg) {
        final int base = Theme.isCurrentThemeDark()
                ? ColorUtils.blendARGB(bg | 0xFF000000, Color.WHITE, 0.08f)
                : ColorUtils.blendARGB(Color.WHITE, Theme.getColor(Theme.key_windowBackgroundGray) | 0xFF000000, 0.25f);
        final int tintColor = SolegramGlass.tintColor(null);
        if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
            final float norm = Math.max(0f, Math.min(1f, LiquidGlassConfig.glassTintAmount / 60f));
            final float tintBlend = 0.14f + (0.85f - 0.14f) * norm;
            return ColorUtils.blendARGB(base | 0xFF000000, tintColor | 0xFF000000, tintBlend);
        }
        return base | 0xFF000000;
    }

    private void invalidateGlass() {
        if (composeModeActive && composeRenderer != null) {
            composeRenderer.markDirty(true);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && noiseSuppressor != null && getMeasuredWidth() > 0) {
            final int headerBottom = searchField.getBottom() > 0 ? searchField.getBottom() : headerBottomPx;
            blurPositionHeader.set(0, -dp(48), getMeasuredWidth(), headerBottom + dp(48));
            noiseSuppressor.setupRenderNodes(blurPositions, 1);
            noiseSuppressor.invalidateResultRenderNodes(capture, getMeasuredWidth(), getMeasuredHeight());
        }
        invalidate();
        actionBar.invalidate();
        searchField.invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(HEIGHT_DP), MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        invalidateGlass();
    }

    private int syncedVersion = Integer.MIN_VALUE, syncedBackground;
    private boolean syncedComposeMode;

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        // presets, tint, toggles or a day/night switch changed the glass: rebuild it once
        final int background = Theme.getColor(Theme.key_windowBackgroundWhite);
        final boolean composeNow = LiquidGlassConfig.isMaterialGlassComposeEnabled() && composeRenderer != null;
        if (syncedComposeMode != composeNow) {
            syncedVersion = LiquidGlassConfig.version;
            syncedBackground = background;
            setupGlass();
            updateColors();
        } else if (syncedVersion != LiquidGlassConfig.version || syncedBackground != background) {
            final boolean first = syncedVersion == Integer.MIN_VALUE;
            final boolean bgChanged = syncedBackground != background;
            syncedVersion = LiquidGlassConfig.version;
            syncedBackground = background;
            if (composeModeActive) {
                composeRenderer.markDirty(bgChanged);
                updateColors();
            } else if (!first) {
                refresh();
            }
        }
        if (composeModeActive && composeRenderer != null) {
            setInlineComposeHostsHidden(true);
            composeRenderer.prepare(getMeasuredWidth(), getMeasuredHeight(), listView, background);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && sourceGlass != null && noiseSuppressor != null && !sourceGlass.inRecording()) {
            // the same recording as on the real screens: the list under the glass, downscaled and blurred
            final Canvas c = sourceGlass.beginRecording(getMeasuredWidth(), getMeasuredHeight());
            c.drawColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            if (SharedConfig.chatBlurEnabled()) {
                noiseSuppressor.draw(c, DownscaleScrollableNoiseSuppressor.DRAW_GLASS);
            }
            sourceGlass.endRecording();
        }
        super.dispatchDraw(canvas);
        if (getWidth() > 0 && getHeight() > 0 && LiquidGlassConfig.glassHighlight > 0) {
            final int rawBorder = Theme.isCurrentThemeDark() ? 0x1EFFFFFF : 0x14000000;
            final int borderColor = SolegramGlass.highlight(rawBorder, true);
            if (Color.alpha(borderColor) != 0) {
                final float half = borderPaint.getStrokeWidth() * 0.5f;
                borderRect.set(half, half, getWidth() - half, getHeight() - half);
                borderPaint.setColor(borderColor);
                final float r = AndroidUtilities.dpf2(CORNER_RADIUS_DP) - half;
                canvas.drawRoundRect(borderRect, r, r, borderPaint);
            }
        }
    }

    @Override
    protected boolean drawChild(@NonNull Canvas canvas, View child, long drawingTime) {
        if (composeModeActive && composeRenderer != null && child == actionBar) {
            composeRenderer.drawPills(canvas, getWidth(), actionBar, searchField, Theme.getColor(Theme.key_windowBackgroundWhite));
        }
        return super.drawChild(canvas, child, drawingTime);
    }

    private float touchStartY, lastTouchY;
    private boolean ownsDrag;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // drags on the chats scroll them under the glass; drags on the header, or past the end of the
        // chats, are left to the settings page
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchStartY = lastTouchY = ev.getY();
                ownsDrag = ev.getY() > searchField.getBottom();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(ownsDrag);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (ownsDrag && getParent() != null) {
                    final float dy = ev.getY() - lastTouchY;
                    if (dy != 0 && !listView.canScrollVertically(dy > 0 ? -1 : 1)) {
                        ownsDrag = false;
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                }
                lastTouchY = ev.getY();
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(rebuild);
        if (composeRenderer != null) {
            composeRenderer.release();
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private static final class ComposePreviewRenderer {
        private final RenderNode backdropNode = new RenderNode("mg_preview_backdrop");
        private final RenderNode blurredNode = new RenderNode("mg_preview_blurred");
        private final PillNode backPill = new PillNode("mg_preview_back");
        private final PillNode titlePill = new PillNode("mg_preview_title");
        private final PillNode menuPill = new PillNode("mg_preview_menu");
        private final PillNode searchPill = new PillNode("mg_preview_search");
        private final Paint fallbackFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackRim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF fallbackRect = new RectF();

        private String shaderSource;
        private boolean shaderFailed;
        private boolean backdropDirty = true;
        private boolean paramsDirty = true;
        private int lastWidth;
        private int lastHeight;
        private int lastBg;
        private float lastBlurPx = -1f;

        ComposePreviewRenderer() {
            fallbackRim.setStyle(Paint.Style.STROKE);
            fallbackRim.setStrokeWidth(AndroidUtilities.dpf2(1f));
        }

        void markDirty(boolean backdrop) {
            if (backdrop) {
                backdropDirty = true;
            }
            paramsDirty = true;
        }

        void prepare(int width, int height, RecyclerListView listView, int bg) {
            if (width <= 0 || height <= 0) {
                return;
            }
            final boolean sizeChanged = width != lastWidth || height != lastHeight || bg != lastBg;
            if (backdropDirty || sizeChanged) {
                lastWidth = width;
                lastHeight = height;
                lastBg = bg;
                backdropDirty = false;
                backdropNode.setPosition(0, 0, width, height);
                backdropNode.setClipToBounds(true);
                final Canvas c = backdropNode.beginRecording(width, height);
                c.drawColor(bg);
                final int count = listView.getChildCount();
                final int listLeft = listView.getLeft();
                final int listTop = listView.getTop();
                for (int i = 0; i < count; i++) {
                    final View child = listView.getChildAt(i);
                    if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) {
                        continue;
                    }
                    c.save();
                    c.translate(listLeft + child.getLeft() + child.getTranslationX(),
                            listTop + child.getTop() + child.getTranslationY());
                    child.draw(c);
                    c.restore();
                }
                backdropNode.endRecording();
                paramsDirty = true;
            }

            final float blurPx = AndroidUtilities.dpf2(LiquidGlassConfig.materialGlassBlurDp());
            if (paramsDirty || Math.abs(blurPx - lastBlurPx) > 0.05f || !blurredNode.hasDisplayList()) {
                lastBlurPx = blurPx;
                paramsDirty = false;
                blurredNode.setPosition(0, 0, width, height);
                blurredNode.setClipToBounds(true);
                if (blurPx >= 0.5f) {
                    blurredNode.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP));
                } else {
                    blurredNode.setRenderEffect(null);
                }
                final Canvas c = blurredNode.beginRecording(width, height);
                c.drawRenderNode(backdropNode);
                blurredNode.endRecording();
            }
        }

        void drawPills(Canvas canvas, int previewWidth, ActionBar actionBar, FragmentSearchField searchField, int bg) {
            if (previewWidth <= 0 || !blurredNode.hasDisplayList()) {
                return;
            }
            if (!shaderFailed && shaderSource == null) {
                try {
                    shaderSource = AndroidUtilities.readRes(R.raw.solegram_glass_shader);
                } catch (Throwable t) {
                    FileLog.e(t);
                    shaderFailed = true;
                }
                if (shaderSource == null || shaderSource.isEmpty()) {
                    shaderFailed = true;
                }
            }

            final int pillRgb = computeMaterialGlassRgb(bg);
            final float fgAlpha = LiquidGlassConfig.materialGlassTintAlpha();
            final float bevelScale = LiquidGlassConfig.materialGlassBevelScale();
            final float refractScale = Math.max(0f, Math.min(3.0f, Math.max(0, Math.min(300, LiquidGlassConfig.glassRefraction)) / 85f));
            final float dispScale = Math.max(0f, Math.min(2.65f, Math.max(0, Math.min(100, LiquidGlassConfig.glassDispersion)) / 38f));
            final float refractionIntensity = Math.max(0.01f, Math.min(2.25f, 0.75f * refractScale));
            final float ior = Math.max(1.01f, Math.min(3.0f, LiquidGlassConfig.glassIndex / 100f));
            final float dispersion = Math.max(0f, Math.min(0.55f, 0.19f * dispScale));
            final float rim = Math.max(0f, Math.min(0.525f, LiquidGlassConfig.materialGlassRimScale() * 0.35f));

            final int s = dp(46);
            final int abLeft = actionBar.getLeft();
            final int abTop = actionBar.getTop();
            final float abCy = abTop + actionBar.getHeight() * 0.5f;
            final int pillTop = Math.round(abCy - s * 0.5f);
            final int pillBottom = pillTop + s;

            int backRight = abLeft + dp(6) + s;
            final View bb = actionBar.getBackButton();
            if (bb != null && bb.getVisibility() == View.VISIBLE && bb.getWidth() > 0) {
                final float bbCx = abLeft + bb.getLeft() + bb.getTranslationX() + bb.getWidth() * 0.5f;
                final int backL = Math.max(dp(4), Math.round(bbCx - s * 0.5f));
                final int backR = backL + s;
                backRight = backR;
                drawSinglePill(canvas, backPill, backL, pillTop, backR, pillBottom, s * 0.5f,
                        pillRgb, fgAlpha, bevelScale, refractionIntensity, ior, dispersion, rim);
            }

            int menuLeft = previewWidth - dp(6) - s;
            final ActionBarMenu menu = actionBar.menu;
            if (menu != null && menu.getVisibility() == View.VISIBLE && menu.getWidth() > 0) {
                final int mLeft = Math.round(abLeft + menu.getLeft() + menu.getTranslationX());
                final int mRight = Math.min(previewWidth - dp(4), Math.round(abLeft + menu.getRight() + menu.getTranslationX()));
                final int menuW = Math.max(s, mRight - mLeft);
                final int drawMenuL = Math.max(backRight + dp(8), mRight - menuW);
                menuLeft = drawMenuL;
                drawSinglePill(canvas, menuPill, drawMenuL, pillTop, mRight, pillBottom, s * 0.5f,
                        pillRgb, fgAlpha, bevelScale, refractionIntensity, ior, dispersion, rim);
            }

            final int titleL = backRight + dp(6);
            final int titleR = menuLeft - dp(6);
            if (titleR - titleL > dp(48)) {
                drawSinglePill(canvas, titlePill, titleL, pillTop, titleR, pillBottom, s * 0.5f,
                        pillRgb, fgAlpha, bevelScale, refractionIntensity, ior, dispersion, rim);
            }

            if (searchField.getVisibility() == View.VISIBLE && searchField.getWidth() > 0 && searchField.getHeight() > 0) {
                final int sL = searchField.getLeft() + searchField.getPaddingLeft();
                final int sT = searchField.getTop() + searchField.getPaddingTop();
                final int sR = searchField.getRight() - searchField.getPaddingRight();
                final int sB = searchField.getBottom() - searchField.getPaddingBottom();
                if (sR > sL && sB > sT) {
                    drawSinglePill(canvas, searchPill, sL, sT, sR, sB, (sB - sT) * 0.5f,
                            pillRgb, fgAlpha, bevelScale, refractionIntensity, ior, dispersion, rim);
                }
            }
        }

        private void drawSinglePill(
                Canvas canvas,
                PillNode pill,
                int left,
                int top,
                int right,
                int bottom,
                float radius,
                int pillRgb,
                float fgAlpha,
                float bevelScale,
                float refractionIntensity,
                float ior,
                float dispersion,
                float rim
        ) {
            final int pw = right - left;
            final int ph = bottom - top;
            if (pw <= 0 || ph <= 0) {
                return;
            }
            if (!canvas.isHardwareAccelerated() || shaderFailed || shaderSource == null) {
                fallbackFill.setColor(ColorUtils.setAlphaComponent(pillRgb, Math.round(fgAlpha * 255f)));
                fallbackRect.set(left, top, right, bottom);
                canvas.drawRoundRect(fallbackRect, radius, radius, fallbackFill);
                if (rim > 0.001f) {
                    final float alpha = Math.min(1f, 0.25f + 0.5f * (rim / 0.35f));
                    fallbackRim.setColor(ColorUtils.setAlphaComponent(Color.WHITE, Math.round(alpha * 255f)));
                    final float half = fallbackRim.getStrokeWidth() * 0.5f;
                    fallbackRect.inset(half, half);
                    canvas.drawRoundRect(fallbackRect, radius - half, radius - half, fallbackRim);
                }
                return;
            }
            try {
                if (pill.shader == null) {
                    pill.shader = new RuntimeShader(shaderSource);
                }
                final float thickness = Math.max(1.5f, Math.min(AndroidUtilities.dpf2(11f) * bevelScale, Math.min(pw, ph) * 0.45f));
                final float fr = (Color.red(pillRgb) / 255f) * fgAlpha;
                final float fg = (Color.green(pillRgb) / 255f) * fgAlpha;
                final float fb = (Color.blue(pillRgb) / 255f) * fgAlpha;
                pill.shader.setFloatUniform("center", pw * 0.5f, ph * 0.5f);
                pill.shader.setFloatUniform("size", pw * 0.5f, ph * 0.5f);
                pill.shader.setFloatUniform("radius", radius, radius, radius, radius);
                pill.shader.setFloatUniform("thickness", thickness);
                pill.shader.setFloatUniform("refract_intensity", refractionIntensity);
                pill.shader.setFloatUniform("refract_index", ior);
                pill.shader.setFloatUniform("foreground_color_premultiplied", fr, fg, fb, fgAlpha);
                pill.shader.setFloatUniform("dispersion", dispersion);
                pill.shader.setFloatUniform("rim", rim);

                pill.node.setPosition(left, top, right, bottom);
                pill.outline.setRoundRect(0, 0, pw, ph, radius);
                pill.node.setOutline(pill.outline);
                pill.node.setClipToOutline(true);
                pill.node.setClipToBounds(true);
                pill.node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(pill.shader, "img"));

                final Canvas c = pill.node.beginRecording(pw, ph);
                c.translate(-left, -top);
                c.drawRenderNode(blurredNode);
                pill.node.endRecording();

                canvas.drawRenderNode(pill.node);
            } catch (Throwable t) {
                shaderFailed = true;
                FileLog.e(t);
            }
        }

        void release() {
            blurredNode.setRenderEffect(null);
            backdropNode.discardDisplayList();
            blurredNode.discardDisplayList();
            backPill.release();
            titlePill.release();
            menuPill.release();
            searchPill.release();
            lastBlurPx = -1f;
            backdropDirty = true;
            paramsDirty = true;
        }

        private static final class PillNode {
            final RenderNode node;
            final Outline outline = new Outline();
            RuntimeShader shader;

            PillNode(String name) {
                node = new RenderNode(name);
            }

            void release() {
                node.setRenderEffect(null);
                node.discardDisplayList();
                shader = null;
            }
        }
    }

    // region Chats under the glass

    private static final int[][] AVATAR_COLORS = {
        {0xFFFF885E, 0xFFFF516A}, {0xFF64BF47, 0xFF4F9CD9}, {0xFF9B7CF4, 0xFF6E5BE0},
        {0xFFFFCD6A, 0xFFFFA85C}, {0xFF54CB68, 0xFF2EAF83}, {0xFF6EC9F7, 0xFF3D9DE8},
    };
    private static final int[] NAMES = {
        R.string.SG_PreviewChat1, R.string.SG_PreviewChat2, R.string.SG_PreviewChat3,
        R.string.SG_PreviewChat4, R.string.SG_PreviewChat5, R.string.SG_PreviewChat6,
    };
    private static final int[] MESSAGES = {
        R.string.SG_PreviewMessage1, R.string.SG_PreviewMessage2, R.string.SG_PreviewMessage3,
        R.string.SG_PreviewMessage4, R.string.SG_PreviewMessage5, R.string.SG_PreviewMessage6,
    };

    private class RowsAdapter extends RecyclerListView.SelectionAdapter {
        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return false;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            final ChatRow row = new ChatRow(parent.getContext());
            row.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));
            return new RecyclerListView.Holder(row);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ((ChatRow) holder.itemView).set(position % NAMES.length);
        }

        @Override
        public int getItemCount() {
            return 48;
        }
    }

    /** A chat list row in Telegram's proportions: avatar, name, last message and time. */
    private static class ChatRow extends View {
        private final Paint avatarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint initialPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint timePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dividerPaint = new Paint();
        private int index;

        ChatRow(Context context) {
            super(context);
            initialPaint.setTextSize(dp(20));
            initialPaint.setTypeface(AndroidUtilities.bold());
            initialPaint.setColor(0xFFFFFFFF);
            initialPaint.setTextAlign(Paint.Align.CENTER);
            namePaint.setTextSize(dp(16));
            namePaint.setTypeface(AndroidUtilities.bold());
            textPaint.setTextSize(dp(15));
            timePaint.setTextSize(dp(13));
        }

        void set(int index) {
            this.index = index;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final float cx = dp(10 + 27), cy = getHeight() / 2f, r = dp(27);
            final int[] colors = AVATAR_COLORS[index % AVATAR_COLORS.length];
            avatarPaint.setShader(new LinearGradient(cx, cy - r, cx, cy + r, colors[0], colors[1], Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, r, avatarPaint);
            final String name = LocaleController.getString(NAMES[index]);
            canvas.drawText(name.substring(0, 1).toUpperCase(), cx, cy - (initialPaint.ascent() + initialPaint.descent()) / 2f, initialPaint);

            namePaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            textPaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            timePaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText3));
            dividerPaint.setColor(Theme.getColor(Theme.key_divider));

            final float textLeft = dp(76);
            final String time = String.format(java.util.Locale.US, "%d:%02d", 9 + index, (index * 17) % 60);
            final float timeW = timePaint.measureText(time);
            canvas.drawText(time, getWidth() - dp(14) - timeW, dp(26), timePaint);
            final float nameMax = getWidth() - textLeft - timeW - dp(24);
            canvas.drawText(TextUtils.ellipsize(name, namePaint, nameMax, TextUtils.TruncateAt.END).toString(), textLeft, dp(26), namePaint);
            final String message = LocaleController.getString(MESSAGES[index]);
            canvas.drawText(TextUtils.ellipsize(message, textPaint, getWidth() - textLeft - dp(14), TextUtils.TruncateAt.END).toString(), textLeft, dp(48), textPaint);
            canvas.drawRect(textLeft, getHeight() - 1, getWidth(), getHeight(), dividerPaint);
        }
    }
    // endregion
}
