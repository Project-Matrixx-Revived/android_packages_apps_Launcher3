/*
 * Copyright (C) 2018-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.quickspace;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.TextUtils;
import android.text.TextUtils.TruncateAt;
import android.util.AttributeSet;
import android.util.Log;
import android.util.SparseArray;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.TextClock;
import android.widget.ImageView;
import android.widget.TextView;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.util.Themes;

import com.android.launcher3.quickspace.QuickspaceController.OnDataListener;
import com.android.launcher3.quickspace.receivers.QuickSpaceActionReceiver;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.graphics.Color;

public class QuickSpaceView extends FrameLayout implements OnDataListener {

    private static final String TAG = "Launcher3:QuickSpaceView";
    private static final boolean DEBUG = false;

    private static final int ANIMATE_IN_DURATION = 300;
    private static final int ANIMATE_OUT_DURATION = 400;
    private static final int CONTENT_FADE_DURATION = 200;

    public ColorStateList mColorStateList;
    public int mQuickspaceBackgroundRes;

    public ViewGroup mQuickspaceContent;
    public ImageView mEventSubIcon;
    public ImageView mNowPlayingIcon;
    public TextView mEventTitleSub;
    public TextView mEventTitleSubColored;
    public TextView mGreetingsExt;
    public TextView mGreetingsExtClock;
    public ViewGroup mWeatherContentSub;
    public ImageView mWeatherIconSub;
    public TextView mWeatherTempSub;
    public TextView mEventTitle;

    // New fields for large style
    public TextView mQuickspaceDayOfWeek;
    public TextClock mQuickspaceClock;
    public TextView mQuickspaceDate;
    public TextView mPSAMessage;
    public ViewGroup mNowPlayingContent;
    public TextView mNowPlayingText;
    public ViewGroup mDateWeatherRow;
    public ViewGroup mContextualInfoRow;

    public boolean mIsQuickEvent;
    public boolean mWeatherAvailable;
    private boolean mFinishedInflate;
    private boolean mListenerRegistered;

    private boolean mIsAlternateStyle = false;
    private boolean mSkipAnimations = false;

    private final SparseArray<CharSequence> mMarqueeText = new SparseArray<>();
    private int mCurrentStyle = -1;

    private boolean mClockColorUpdateActive = false;

    public QuickspaceController mController;

    private final View.OnClickListener mWeatherClick =
            v -> QuickSpaceActionReceiver.openWeather(v, mController);

    private final Handler mClockColorHandler = new Handler(Looper.getMainLooper());

    private final Runnable mClockColorRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                if (mQuickspaceClock != null && mQuickspaceClock.isAttachedToWindow()) {
                    updateClockColor();
                }
            } catch (Throwable t) {
                // ignore to avoid crashing UI
            } finally {
                // re-run every second
                if (mClockColorUpdateActive) {
                    mClockColorHandler.postDelayed(this, 1000);
                }
            }
        }
    };

    private void updateClockColor() {
        if (mQuickspaceClock == null) return;
        
        CharSequence text = mQuickspaceClock.getText();
        if (text instanceof Spanned) return;
        if (text != null) {
            String time = text.toString();
            int colon = time.indexOf(':');
            if (colon > 0) {
                int hourColor = Color.parseColor("#FE4543");
                int minuteColor = mQuickspaceClock.getCurrentTextColor();
                SpannableString styled = new SpannableString(time);
                styled.setSpan(new ForegroundColorSpan(hourColor), 0, colon, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                styled.setSpan(new ForegroundColorSpan(minuteColor), colon, styled.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                mQuickspaceClock.setText(styled);
            }
        }
    }

    private void startClockColorUpdater() {
        if (!mClockColorUpdateActive) {
            mClockColorUpdateActive = true;
            mClockColorHandler.removeCallbacks(mClockColorRunnable);
            mClockColorHandler.post(mClockColorRunnable);
        }
    }

    private void stopClockColorUpdater() {
        mClockColorUpdateActive = false;
        mClockColorHandler.removeCallbacks(mClockColorRunnable);
    }

    public QuickSpaceView(Context context, AttributeSet set) {
        super(context, set);
        if (!LauncherPrefs.SHOW_QUICKSPACE.get(context)) return;
        try {
            mController = new QuickspaceController(context);
        } catch (LinkageError e) {
            // Keep the workspace usable if the controller fails to load.
            Log.e(TAG, "Failed to create quickspace controller", e);
            return;
        }
        mColorStateList = ColorStateList.valueOf(Themes.getAttrColor(getContext(), R.attr.workspaceTextColor));
        mQuickspaceBackgroundRes = R.drawable.bg_quickspace;
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    public void onDataUpdated() {
        if (mController == null) return;
        // Determine current style with backward compatibility
        int style = getCurrentStyle();
        
        if (mEventTitle == null || mCurrentStyle != style) {
            prepareLayout(style);
        }
        mIsQuickEvent = mController.isQuickEvent();
        mWeatherAvailable = mController.isWeatherAvailable();
        updateView(style);
        mSkipAnimations = false;
    }

    private int getCurrentStyle() {
        try {
            String styleValue = LauncherPrefs.QUICKSPACE_UI_STYLE.get(getContext());
            return Integer.parseInt(styleValue);
        } catch (NumberFormatException e) {
            // Fallback to old preference for backward compatibility
            return LauncherPrefs.SHOW_QUICKSPACE_ALT.get(getContext()) ? 1 : 0;
        }
    }

    private void updateView(int style) {
        switch (style) {
            case 2:
                loadLargeStyle();
                break;
            case 1: // Extended
            case 0: // Default
            default:
                loadDoubleLine(style == 1);
                break;
        }
    }

    private void loadLargeStyle() {
        if (mController == null) return;
        if (mQuickspaceDayOfWeek == null) return; // Views not inflated for this style

        mQuickspaceDayOfWeek.setText(QuickEventsController.getDayOfWeek(getContext()));
        mQuickspaceDate.setText(QuickEventsController.getShortDate(getContext()));

        if (mQuickspaceClock != null) {
            updateClockColor();
        }
        
        if (mWeatherContentSub != null) {
            mWeatherContentSub.setVisibility(View.VISIBLE);
        }

        if (mDateWeatherRow != null) {
            mDateWeatherRow.setVisibility(View.VISIBLE);
        }

        bindWeather(mWeatherContentSub, mWeatherTempSub, mWeatherIconSub);

        boolean isNowPlaying = mController.getEventController().isNowPlaying();
        if (isNowPlaying && mNowPlayingContent != null) {
            if (mContextualInfoRow != null) mContextualInfoRow.setVisibility(View.VISIBLE);
            if (mPSAMessage != null) mPSAMessage.setVisibility(View.GONE);
            mNowPlayingContent.setVisibility(View.VISIBLE);
            String nowPlaying = mController.getEventController().getTitle() + " - " + mController.getEventController().getActionTitle();
            if (mNowPlayingText != null) mNowPlayingText.setText(nowPlaying);
            mNowPlayingContent.setOnClickListener(mController.getEventController().getAction());
        } else {
            if (mNowPlayingContent != null) mNowPlayingContent.setVisibility(View.GONE);
            if (mIsQuickEvent && LauncherPrefs.SHOW_QUICKSPACE_PSONALITY.get(getContext()) && mPSAMessage != null) {
                if (mContextualInfoRow != null) mContextualInfoRow.setVisibility(View.VISIBLE);
                mPSAMessage.setVisibility(View.VISIBLE);
                mPSAMessage.setText(mController.getEventController().getActionTitle());
                mPSAMessage.setOnClickListener(mController.getEventController().getAction());
                maybeSetMarquee(mPSAMessage);
            } else {
                if (mContextualInfoRow != null) mContextualInfoRow.setVisibility(View.GONE);
            }
        }
    }

    private final void loadDoubleLine(boolean useAlternativeQuickspaceUI) {
        mEventTitle.setText(mController.getEventController().getTitle());
        if (useAlternativeQuickspaceUI) {
            String greetingsExt = mController.getEventController().getGreetings();
            if (mGreetingsExt != null) {
                if (greetingsExt != null && !greetingsExt.isEmpty()) {
                    mGreetingsExt.setVisibility(View.VISIBLE);
                    mGreetingsExt.setText(greetingsExt);
                    mGreetingsExt.setEllipsize(TruncateAt.END);
                    mGreetingsExt.setOnClickListener(mController.getEventController().getAction());
                } else {
                    mGreetingsExt.setVisibility(View.GONE);
                }
            }
            String greetingsExtClock = mController.getEventController().getClockExt();
            if (mGreetingsExtClock != null) {
                if (greetingsExtClock != null && !greetingsExtClock.isEmpty()) {
                    mGreetingsExtClock.setVisibility(View.VISIBLE);
                    mGreetingsExtClock.setText(greetingsExtClock);
                    mGreetingsExtClock.setOnClickListener(mController.getEventController().getAction());
                } else {
                    mGreetingsExtClock.setVisibility(View.GONE);
                }
            }
        }
        boolean shouldShowPsa = mIsQuickEvent && (LauncherPrefs.SHOW_QUICKSPACE_PSONALITY.get(getContext()) ||
                        mController.getEventController().isNowPlaying());
        if (shouldShowPsa) {
            maybeSetMarquee(mEventTitle);
            mEventTitle.setOnClickListener(mController.getEventController().getAction());
            mEventTitleSub.setText(mController.getEventController().getActionTitle());
            maybeSetMarquee(mEventTitleSub);
            mEventTitleSub.setOnClickListener(mController.getEventController().getAction());

            animateIn(mEventTitleSub);

            if (useAlternativeQuickspaceUI) {
                if (mController.getEventController().isNowPlaying()) {
                    animateOut(mEventSubIcon);
                    animateIn(mEventTitleSubColored);
                    animateIn(mNowPlayingIcon);
                    mNowPlayingIcon.setOnClickListener(mController.getEventController().getAction());
                    mEventTitleSubColored.setText(getContext().getString(R.string.qe_now_playing_by));
                    mEventTitleSubColored.setOnClickListener(mController.getEventController().getAction());
                } else {
                    setEventSubIcon();
                    animateOut(mEventTitleSubColored);
                    animateOut(mNowPlayingIcon);
                }
            } else {
                setEventSubIcon();
            }
        } else {
            animateOut(mEventTitleSub);
            animateOut(mEventSubIcon);
            if (useAlternativeQuickspaceUI) {
                animateOut(mEventTitleSubColored);
                animateOut(mNowPlayingIcon);
            }
        }
        bindWeather(mWeatherContentSub, mWeatherTempSub, mWeatherIconSub);
    }

    private void maybeSetMarquee(final TextView tv) {
        if (tv == null) return;
        final CharSequence text = tv.getText();
        final int id = tv.getId();
        if (id != View.NO_ID && TextUtils.equals(mMarqueeText.get(id), text)) {
            return;
        }
        if (id != View.NO_ID) {
            mMarqueeText.put(id, text == null ? "" : text.toString());
        }
        tv.setSelected(false);
        tv.setEllipsize(TruncateAt.END);
        final float textWidth = tv.getPaint().measureText(text == null ? "" : text.toString());
        final ViewTreeObserver vto = tv.getViewTreeObserver();
        vto.addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                remove();
                if (!tv.isAttachedToWindow()) return;
                Layout layout = tv.getLayout();
                if (layout != null && layout.getEllipsizedWidth() < textWidth) {
                    tv.post(() -> {
                        if (!tv.isAttachedToWindow()) return;
                        tv.setEllipsize(TruncateAt.MARQUEE);
                        tv.setMarqueeRepeatLimit(1);
                        tv.setSelected(true);
                    });
                }
            }

            private void remove() {
                if (vto.isAlive()) {
                    vto.removeOnGlobalLayoutListener(this);
                } else {
                    tv.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                }
            }
        });
    }

    private void setEventSubIcon() {
        Drawable icon = mController.getEventController().getActionIcon();
        if (icon != null) {
            mEventSubIcon.setImageTintList(mController.getEventController().isNowPlaying() ? null : mColorStateList);
            mEventSubIcon.setImageDrawable(icon);
            mEventSubIcon.setOnClickListener(mController.getEventController().getAction());
            animateIn(mEventSubIcon);
        } else {
            animateOut(mEventSubIcon);
        }
    }

    private final void bindWeather(View container, TextView title, ImageView icon) {
        if (container == null) return;
        if (!mWeatherAvailable || mController.getEventController().isNowPlaying()) {
            animateOut(container);
            return;
        }
        String weatherTemp = mController.getWeatherTemp();
        if (weatherTemp == null || weatherTemp.isEmpty()) {
            animateOut(container);
            return;
        }
        container.setOnClickListener(mWeatherClick);
        title.setText(weatherTemp);
        title.setOnClickListener(mWeatherClick);
        Drawable d = mController.getWeatherIcon();
        icon.setImageDrawable(d);
        icon.setOnClickListener(mWeatherClick);
        icon.setVisibility(d != null ? View.VISIBLE : View.GONE);
        animateIn(container);
    }

    private final void loadViews() {
        mEventTitle = (TextView) findViewById(R.id.quick_event_title);
        mEventTitleSub = (TextView) findViewById(R.id.quick_event_title_sub);
        mEventTitleSubColored = (TextView) findViewById(R.id.quick_event_title_sub_colored);
        mNowPlayingIcon = (ImageView) findViewById(R.id.now_playing_icon_sub);
        mEventSubIcon = (ImageView) findViewById(R.id.quick_event_icon_sub);
        mWeatherIconSub = (ImageView) findViewById(R.id.quick_event_weather_icon);
        mQuickspaceContent = (ViewGroup) findViewById(R.id.quickspace_content);
        mWeatherContentSub = (ViewGroup) findViewById(R.id.quick_event_weather_content);
        mWeatherTempSub = (TextView) findViewById(R.id.quick_event_weather_temp);

        // Load views based on current style
        if (mCurrentStyle == 1) { // Extended style
            mGreetingsExtClock = (TextView) findViewById(R.id.extended_greetings_clock);
            mGreetingsExt = (TextView) findViewById(R.id.extended_greetings);
        } else if (mCurrentStyle == 2) { // Large style
            mQuickspaceDayOfWeek = findViewById(R.id.quickspace_day_of_week);
            mQuickspaceClock = findViewById(R.id.quickspace_clock);
            mQuickspaceDate = findViewById(R.id.quickspace_date);
            mPSAMessage = findViewById(R.id.quickspace_psa_message);
            mNowPlayingContent = findViewById(R.id.now_playing_content);
            mNowPlayingText = findViewById(R.id.now_playing_text);
            mDateWeatherRow = findViewById(R.id.date_weather_row);
            mContextualInfoRow = findViewById(R.id.contextual_info_row);
        }
        
        // Fallback for backward compatibility
        if (mCurrentStyle == -1 && LauncherPrefs.SHOW_QUICKSPACE_ALT.get(getContext())) {
            mGreetingsExtClock = (TextView) findViewById(R.id.extended_greetings_clock);
            mGreetingsExt = (TextView) findViewById(R.id.extended_greetings);
        } else {
            mGreetingsExtClock = null;
            mGreetingsExt = null;
        }
    }

    private void clearOldViewState() {
        mMarqueeText.clear();
        View[] vs = new View[]{ mQuickspaceContent, mEventTitle, mEventTitleSub, mEventTitleSubColored,
                mGreetingsExt, mGreetingsExtClock, mNowPlayingIcon, mEventSubIcon,
                mWeatherContentSub, mWeatherIconSub, mWeatherTempSub };
        for (View v : vs) if (v != null) {
            v.animate().cancel();
            v.setAlpha(1f);
            v.setTranslationY(0f);
            v.setOnClickListener(null);
            if (v instanceof ImageView) {
                ImageView iv = (ImageView) v;
                iv.setImageDrawable(null);
                iv.setImageBitmap(null);
                iv.setBackground(null);
            } else if (v instanceof TextView) {
                TextView tv = (TextView) v;
                tv.setSelected(false);
                tv.setEllipsize(null);
                tv.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
                tv.setBackground(null);
            } else {
                v.setBackground(null);
            }
        }
    }

    private void prepareLayout(boolean alt) {
        // Convert boolean to style for backward compatibility
        int style = alt ? 1 : 0;
        prepareLayout(style);
    }

    private void prepareLayout(int style) {
        
        mCurrentStyle = style;
        mIsAlternateStyle = (style == 1); // For backward compatibility
        mSkipAnimations = true;

        int insertIndex = (mQuickspaceContent != null) ? indexOfChild(mQuickspaceContent) : -1;
        if (mQuickspaceContent != null) {
            clearOldViewState();
            removeView(mQuickspaceContent);
        }
        int layoutId;
        switch (style) {
            case 1:
                layoutId = R.layout.quickspace_alternate_double;
                break;
            case 2:
                layoutId = R.layout.quickspace_large_style;
                break;
            default:
                layoutId = R.layout.quickspace_doubleline;
        }
        
        addView(LayoutInflater.from(getContext()).inflate(layoutId, this, false),
                insertIndex < 0 ? -1 : insertIndex);

        loadViews();
        getQuickSpaceView();
        setBackgroundResource(mQuickspaceBackgroundRes);
    }

    private void getQuickSpaceView() {
        final View content = mQuickspaceContent;
        if (content == null) return;
        content.animate().cancel();
        if (content.getVisibility() == View.VISIBLE && content.getAlpha() == 1f) {
            return;
        }
        content.setVisibility(View.VISIBLE);
        if (!isShown()) {
            content.setAlpha(1f);
            return;
        }
        content.setAlpha(0f);
        content.animate()
            .alpha(1f)
            .setDuration(CONTENT_FADE_DURATION)
            .withEndAction(() -> content.setAlpha(1f))
            .start();
    }

    private static final Interpolator ANIMATE_IN = new DecelerateInterpolator();
    private static final Interpolator ANIMATE_OUT = new AccelerateInterpolator();

    private void animateIn(View view) {
        if (view == null) return;
        view.animate().cancel();
        if (view.getVisibility() == View.VISIBLE
                && view.getAlpha() == 1f
                && view.getTranslationY() == 0f) {
            return; // Already fully settled
        }
        if (mSkipAnimations || view.getHeight() == 0 || !isShown()) {
            view.setVisibility(View.VISIBLE);
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.setVisibility(View.VISIBLE);
        view.setAlpha(0f);
        view.setTranslationY(view.getHeight() / 2f);
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(ANIMATE_IN_DURATION)
            .setInterpolator(ANIMATE_IN)
            .withEndAction(() -> {
                view.setAlpha(1f);
                view.setTranslationY(0f);
            })
            .start();
    }

    private void animateOut(View view) {
        if (view == null) return;
        view.animate().cancel();
        if (view.getVisibility() != View.VISIBLE) {
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        if (mSkipAnimations || view.getHeight() == 0 || !isShown()) {
            view.setVisibility(View.GONE);
            view.setAlpha(1f);
            view.setTranslationY(0f);
            return;
        }
        view.animate()
            .alpha(0f)
            .translationY(view.getHeight() / 2f)
            .setDuration(ANIMATE_OUT_DURATION)
            .setInterpolator(ANIMATE_OUT)
            .withEndAction(() -> {
                view.setVisibility(View.GONE);
                view.setAlpha(1f);
                view.setTranslationY(0f);
            })
            .start();
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        startClockColorUpdater();

        
        if (mController != null && mFinishedInflate && !mListenerRegistered) {
            mListenerRegistered = true;
            mSkipAnimations = true;
            mController.addListener(this);
        }
    }

    @Override
    public void onDetachedFromWindow() {
        if (mController != null) {
            clearOldViewState();
            setBackground(null);
            mController.onPause();
            if (mListenerRegistered) {
                mController.removeListener(this);
                mListenerRegistered = false;
            }
        }
        
        // Stop clock color updates to avoid leaks
        stopClockColorUpdater();
        
        super.onDetachedFromWindow();
    }

    @Override
    public void onFinishInflate() {
        super.onFinishInflate();
        if (mController == null) return;
        loadViews();

        if (mQuickspaceClock != null) {
            startClockColorUpdater();
        }

        mFinishedInflate = true;
        if (isAttachedToWindow() && !mListenerRegistered) {
            mSkipAnimations = true;
            mController.addListener(this);
            mListenerRegistered = true;
        }
    }

    public void onPause() {
        if (mController != null) mController.onPause();
    }

    public void onResume() {
        if (mController != null && mListenerRegistered) mController.onResume();
        if (mQuickspaceClock != null) {
            updateClockColor();
            startClockColorUpdater();
        }
    }

    public void onDestroy() {
        if (mController == null) return;
        mController.onDestroy();
        mController = null;
        mMarqueeText.clear();
        mQuickspaceContent = null;
        mEventSubIcon = null;
        mNowPlayingIcon = null;
        mEventTitleSub = null;
        mEventTitleSubColored = null;
        mGreetingsExt = null;
        mGreetingsExtClock = null;
        mWeatherContentSub = null;
        mWeatherIconSub = null;
        mWeatherTempSub = null;
        mEventTitle = null;
    }

    public void setPadding(int n, int n2, int n3, int n4) {
        super.setPadding(0, 0, 0, 0);
    }
}
