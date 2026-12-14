/*
 * SPDX-FileCopyrightText: MatrixxRevived
 * SPDX-License-Identifier: Apache-2.0
 *
 * App info bottom sheet (originally from Shade Launcher), rebuilt on AbstractSlideInView
 * because A17 removed WidgetsBottomSheet.
 */

package com.android.launcher3.customization;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.THREAD_POOL_EXECUTOR;

import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.util.Pair;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.BaseActivity;
import com.android.launcher3.R;
import com.android.launcher3.icons.pack.IconPackManager;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.util.AppReloader;
import com.android.launcher3.util.BlurBackgroundHelper;
import com.android.launcher3.util.ComponentKey;
import com.android.launcher3.util.PackageManagerHelper;
import com.android.launcher3.views.AbstractSlideInView;

public class InfoBottomSheet extends AbstractSlideInView<BaseActivity> {
    private static final int DEFAULT_CLOSE_DURATION = 200;

    private final BlurBackgroundHelper mBlurBackgroundHelper;
    private TextView mTitle;
    private LinearLayout mRows;
    private ItemInfo mItemInfo;
    private Rect mSourceBounds;

    private TextView mVersionSummary;
    private TextView mLastUpdateSummary;
    private TextView mSourceSummary;
    private View mSourceRow;

    public InfoBottomSheet(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public InfoBottomSheet(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mBlurBackgroundHelper = mActivityContext.getActivityComponent().getBlurBackgroundHelper();
        setWillNotDraw(false);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mContent = findViewById(R.id.app_info_content);
        mTitle = findViewById(R.id.app_info_title);
        mRows = findViewById(R.id.app_info_rows);
        mContent.setBackground(
                getContext().getDrawable(R.drawable.bg_rounded_corner_bottom_sheet).mutate());
    }

    /** Fills the sheet for {@code itemInfo} and slides it in. */
    public void show(ItemInfo itemInfo, Rect sourceBounds) {
        mItemInfo = itemInfo;
        mSourceBounds = sourceBounds;
        final ComponentName cn = itemInfo.getTargetComponent();

        mTitle.setText(itemInfo.title == null || itemInfo.title.length() == 0
                ? getContext().getString(R.string.app_info_title) : itemInfo.title);

        mRows.removeAllViews();
        mVersionSummary = addRow(R.drawable.ic_app_info_version, R.string.app_info_version, null);
        mLastUpdateSummary =
                addRow(R.drawable.ic_app_info_last_update, R.string.app_info_last_update, null);
        mSourceSummary = addRow(R.drawable.ic_app_info_source, R.string.app_info_source, null);
        mSourceRow = (View) mSourceSummary.getParent().getParent();

        final ComponentKey key = itemInfo.getComponentKey();
        if (key != null && !IconPackManager.get(getContext()).getProviderNames().isEmpty()) {
            addRow(R.drawable.ic_app_info_icon_pack, R.string.icon_pack_title,
                    v -> openIconPicker(key));
        }
        addRow(R.drawable.ic_info_no_shadow, R.string.app_info_more, v -> openSystemAppInfo());

        attachToContainer();
        post(this::applySheetBlur);
        mIsOpen = false;
        animateOpenSelf();

        if (cn == null) return;
        final Context ctx = getContext().getApplicationContext();
        THREAD_POOL_EXECUTOR.execute(() -> {
            MetadataExtractor extractor = new MetadataExtractor(ctx, cn);
            final CharSequence source = extractor.getSource();
            final CharSequence lastUpdate = extractor.getLastUpdate();
            final CharSequence version = cn.getPackageName() + " " + ctx.getString(
                    R.string.app_info_version_value,
                    extractor.getVersionName(), extractor.getVersionCode());
            final Intent marketIntent = extractor.getMarketIntent();
            MAIN_EXECUTOR.execute(() -> {
                setSummary(mVersionSummary, version);
                setSummary(mLastUpdateSummary, lastUpdate);
                setSummary(mSourceSummary, source);
                if (marketIntent != null) {
                    mSourceRow.setOnClickListener(v -> {
                        close(true);
                        tryStart(marketIntent);
                    });
                }
            });
        });
    }

    private static void setSummary(TextView view, CharSequence text) {
        view.setText(text);
        view.setVisibility(text == null || text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    /** Adds an icon + title (+ summary) row and returns its summary view. */
    private TextView addRow(int iconRes, int titleRes, View.OnClickListener onClick) {
        final Context ctx = getContext();
        final int pad = dp(16);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(24), dp(12), pad, dp(12));
        row.setMinimumHeight(dp(64));
        if (onClick != null) {
            TypedValue tv = new TypedValue();
            ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);
            row.setOnClickListener(onClick);
        }

        ImageView icon = new ImageView(ctx);
        icon.setImageResource(iconRes);
        icon.setImageTintList(
                ColorStateList.valueOf(resolveColor(android.R.attr.textColorPrimary)));
        row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.setMarginStart(dp(24));
        row.addView(texts, tlp);

        TextView title = new TextView(ctx);
        title.setText(titleRes);
        title.setTextAppearance(android.R.style.TextAppearance_Material_Subhead);
        title.setTextColor(resolveColor(android.R.attr.textColorPrimary));
        texts.addView(title);

        TextView summary = new TextView(ctx);
        summary.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
        summary.setTextColor(resolveColor(android.R.attr.textColorSecondary));
        summary.setVisibility(View.GONE);
        texts.addView(summary);

        mRows.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return summary;
    }

    private int resolveColor(int attr) {
        TypedValue tv = new TypedValue();
        getContext().getTheme().resolveAttribute(attr, tv, true);
        if (tv.resourceId != 0) {
            return getContext().getColorStateList(tv.resourceId).getDefaultColor();
        }
        return tv.data;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void openIconPicker(ComponentKey key) {
        close(false);
        IconPickerBottomSheet picker = (IconPickerBottomSheet) mActivityContext.getLayoutInflater()
                .inflate(R.layout.icon_picker_bottom_sheet, mActivityContext.getDragLayer(), false);
        picker.show(key, () -> AppReloader.get(getContext()).reload(key));
    }

    private void openSystemAppInfo() {
        close(true);
        PackageManagerHelper.startDetailsActivityForInfo(getContext(), mItemInfo,
                mSourceBounds, ActivityOptions.makeBasic().toBundle());
    }

    private void tryStart(Intent intent) {
        try {
            getContext().startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void applySheetBlur() {
        Drawable surface = mContent.getBackground();
        if (surface instanceof GradientDrawable) {
            GradientDrawable gd = (GradientDrawable) surface.mutate();
            if (gd.getColor() != null) {
                gd.setColor(mBlurBackgroundHelper.getPopupBlurSurfaceColor(
                        gd.getColor().getDefaultColor()));
            }
            mContent.setBackground(gd);
        }
        mBlurBackgroundHelper.applyPopupBlurBackground(mContent);
    }

    private void animateOpenSelf() {
        if (mIsOpen || mOpenCloseAnimation.getAnimationPlayer().isRunning()) {
            return;
        }
        mIsOpen = true;
        setUpDefaultOpenAnimation().start();
    }

    @Override
    protected void handleClose(boolean animate) {
        handleClose(animate, DEFAULT_CLOSE_DURATION);
    }

    @Override
    protected void onCloseComplete() {
        mBlurBackgroundHelper.releasePopupBlurBackground(mContent);
        super.onCloseComplete();
    }

    @Override
    protected boolean isOfType(@AbstractFloatingView.FloatingViewType int type) {
        // Shares the icon picker's type: both are launcher bottom sheets for one app.
        return (type & AbstractFloatingView.TYPE_ICON_PICKER_BOTTOM_SHEET) != 0;
    }

    @Override
    protected Pair<View, String> getAccessibilityTarget() {
        return Pair.create(mTitle, String.valueOf(mTitle.getText()));
    }
}
