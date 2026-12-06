package com.cockpit406.diagnostic;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/**
 * Grand flocon au centre de l'écran quand on accélère trop fort moteur froid, puis message « Température OK ».
 * Ne capte aucun toucher : l'écran reste utilisable dessous.
 */
final class ColdEngineOverlay extends FrameLayout {
    private static final int WHITE = Color.rgb(243, 246, 247), MUTED = Color.rgb(160, 177, 188), LIME = Color.rgb(214, 241, 57);
    private final LinearLayout card;
    private final GradientDrawable surround = new GradientDrawable();
    private final SnowflakeView snowflake;
    private final TextView title, message, detail, oil;
    private ColdEngineAdvice.State shown = ColdEngineAdvice.State.HIDDEN;

    ColdEngineOverlay(Activity activity) {
        super(activity);
        setVisibility(GONE);
        setClickable(false);
        setFocusable(false);

        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(28), dp(20), dp(28), dp(20));
        surround.setColor(Color.argb(235, 17, 25, 33));
        surround.setCornerRadius(dp(24));
        card.setBackground(surround);
        card.setClickable(false);
        addView(card, new FrameLayout.LayoutParams(dp(460), -2, Gravity.CENTER));

        snowflake = new SnowflakeView(activity);
        card.addView(snowflake, new LinearLayout.LayoutParams(dp(150), dp(150)));
        title = label(34, WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(title);
        message = label(20, WHITE);
        card.addView(message);
        detail = label(16, MUTED);
        LinearLayout.LayoutParams detailLayout = new LinearLayout.LayoutParams(-2, -2);
        detailLayout.setMargins(0, dp(8), 0, 0);
        card.addView(detail, detailLayout);
        oil = label(12, MUTED);
        LinearLayout.LayoutParams oilLayout = new LinearLayout.LayoutParams(-2, -2);
        oilLayout.setMargins(0, dp(10), 0, 0);
        card.addView(oil, oilLayout);
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView label(int size, int color) {
        TextView text = new TextView(getContext());
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.CENTER);
        return text;
    }

    /** Affiche l'état calculé par ColdEngineAdvice (alerte ou température OK) ; sinon se cache. */
    void show(ColdEngineAdvice advice) {
        ColdEngineAdvice.State state = advice.state();
        if (state == ColdEngineAdvice.State.WARNING) {
            surround.setStroke(dp(3), SnowflakeView.ICE_BLUE);
            snowflake.setVisibility(VISIBLE);
            title.setTextColor(SnowflakeView.ICE_BLUE);
            title.setText("Moteur froid");
            message.setText("N’accélère pas trop fort :\nc’est pour sa santé.");
            int coolant = (int) Math.round(advice.coolant());
            detail.setText(advice.cause() == ColdEngineAdvice.Cause.RPM
                    ? String.format(Locale.FRANCE, "Reste sous %,d tr/min · eau %d °C", ColdEngineAdvice.rpmLimit(advice.coolant()), coolant)
                    : String.format(Locale.FRANCE, "Appuie moins fort sur l’accélérateur · eau %d °C", coolant));
            oil.setVisibility(GONE);
        } else if (state == ColdEngineAdvice.State.WARM_MESSAGE) {
            surround.setStroke(dp(3), LIME);
            snowflake.setVisibility(GONE);
            title.setTextColor(LIME);
            title.setText("Température OK");
            message.setText("Tu peux pousser un peu.");
            detail.setText(String.format(Locale.FRANCE, "Eau %d °C", Math.round(advice.coolant())));
            oil.setText("Attention à la température de l’huile en forte charge :\nelle chauffe moins vite que l’eau.");
            oil.setVisibility(VISIBLE);
        }
        boolean visible = state == ColdEngineAdvice.State.WARNING || state == ColdEngineAdvice.State.WARM_MESSAGE;
        if (visible && shown != state) {
            setVisibility(VISIBLE);
            // Le flocon « grossit » depuis la petite taille vers le centre de l'écran.
            card.setScaleX(0.25f);
            card.setScaleY(0.25f);
            card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(350).start();
        } else if (!visible && getVisibility() != GONE) {
            card.animate().cancel();
            setVisibility(GONE);
        }
        shown = visible ? state : ColdEngineAdvice.State.HIDDEN;
    }

    void hide() {
        card.animate().cancel();
        setVisibility(GONE);
        shown = ColdEngineAdvice.State.HIDDEN;
    }
}
