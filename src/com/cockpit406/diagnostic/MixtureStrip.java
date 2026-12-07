package com.cockpit406.diagnostic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Bandeau « Mélange » de l'écran principal : jauge pauvre · équilibré · riche et un mot simple. */
final class MixtureStrip extends LinearLayout {
    private static final int PANEL = Color.rgb(23, 31, 38), WHITE = Color.rgb(243, 246, 247), MUTED = Color.rgb(160, 177, 188);
    private static final int LIME = Color.rgb(214, 241, 57), AMBER = Color.rgb(255, 191, 86);
    private final Bar bar;
    private final TextView state, detail;
    private MixtureEstimate.Kind shown;

    MixtureStrip(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(dp(12), dp(4), dp(12), dp(4));
        GradientDrawable background = new GradientDrawable();
        background.setColor(PANEL);
        background.setCornerRadius(dp(8));
        setBackground(background);

        // Lisible en roulant (07/12/2026) : 18, 21 et 15 au lieu de 13, 18 et 11, en semi-gras.
        TextView name = text("Mélange", 18, MUTED);
        name.setTypeface(MEDIUM);
        addView(name, new LayoutParams(dp(96), -2));
        bar = new Bar(context);
        addView(bar, new LayoutParams(0, -1, 1));
        LinearLayout words = new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setPadding(dp(14), 0, 0, 0);
        state = text("—", 21, WHITE);
        detail = text("Aucune mesure en direct", 15, MUTED);
        detail.setTypeface(MEDIUM);
        words.addView(state);
        words.addView(detail);
        addView(words, new LayoutParams(dp(300), -2));
        show(MixtureEstimate.Kind.NONE, Double.NaN);
    }

    private static final android.graphics.Typeface MEDIUM = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL);

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView text(String value, int size, int color) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setMaxLines(1);
        text.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return text;
    }

    void show(MixtureEstimate.Kind kind, double position) {
        bar.setPosition(position, color(kind));
        if (kind == shown) return;
        shown = kind;
        state.setText(MixtureEstimate.title(kind));
        state.setTextColor(color(kind));
        detail.setText(MixtureEstimate.detail(kind));
    }

    private static int color(MixtureEstimate.Kind kind) {
        switch (kind) {
            case BALANCED: return LIME;
            case LEAN: case RICH: return AMBER;
            case LEAN_DECEL: case RICH_LOAD: return WHITE;
            default: return MUTED;
        }
    }

    /** Jauge horizontale : trois zones et un repère rond à la moyenne des 5 dernières secondes. */
    private static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private double position = Double.NaN;
        private int markColor = MUTED;

        Bar(Context context) { super(context); }

        void setPosition(double value, int color) {
            if (Double.compare(value, position) == 0 && color == markColor) return;
            position = value;
            markColor = color;
            invalidate();
        }

        private float dp(float value) { return value * getResources().getDisplayMetrics().density; }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float left = dp(8), right = getWidth() - dp(8), mid = getHeight() * 0.38f, half = dp(4);
            if (right <= left) return;
            float width = right - left;
            float lean = left + width * (float) (MixtureEstimate.LEAN_MV / MixtureEstimate.FULL_SCALE_MV);
            float rich = left + width * (float) (MixtureEstimate.RICH_MV / MixtureEstimate.FULL_SCALE_MV);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(64, 78, 90));
            rect.set(left, mid - half, lean - dp(1), mid + half);
            canvas.drawRoundRect(rect, half, half, paint);
            rect.set(rich + dp(1), mid - half, right, mid + half);
            canvas.drawRoundRect(rect, half, half, paint);
            paint.setColor(Color.rgb(92, 112, 60));
            rect.set(lean + dp(1), mid - half, rich - dp(1), mid + half);
            canvas.drawRoundRect(rect, half, half, paint);
            paint.setColor(MUTED);
            paint.setTextSize(dp(15));
            paint.setTypeface(MEDIUM);
            float labelY = getHeight() - dp(3);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText("pauvre", left, labelY, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("équilibré", (lean + rich) / 2f, labelY, paint);
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText("riche", right, labelY, paint);
            if (Double.isNaN(position)) return;
            float x = left + width * (float) position;
            paint.setColor(Color.rgb(13, 18, 23));
            canvas.drawCircle(x, mid, dp(9), paint);
            paint.setColor(markColor);
            canvas.drawCircle(x, mid, dp(7), paint);
        }
    }
}
