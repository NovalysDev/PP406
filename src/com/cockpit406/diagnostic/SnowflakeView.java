package com.cockpit406.diagnostic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** Flocon de neige bleu dessiné à la main : 6 branches avec deux paires de ramures. */
final class SnowflakeView extends View {
    static final int ICE_BLUE = Color.rgb(79, 163, 255);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    SnowflakeView(Context context) {
        super(context);
        paint.setColor(ICE_BLUE);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Moteur froid");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cx = getWidth() / 2f, cy = getHeight() / 2f;
        float radius = Math.min(cx, cy) * 0.86f;
        if (radius <= 0) return;
        paint.setStrokeWidth(Math.max(2f, radius * 0.11f));
        for (int arm = 0; arm < 6; arm++) {
            canvas.save();
            canvas.rotate(arm * 60f, cx, cy);
            canvas.drawLine(cx, cy, cx, cy - radius, paint);
            for (float at : new float[]{0.45f, 0.72f}) {
                float y = cy - radius * at, branch = radius * (at < 0.5f ? 0.30f : 0.22f);
                canvas.drawLine(cx, y, cx - branch * 0.78f, y - branch * 0.62f, paint);
                canvas.drawLine(cx, y, cx + branch * 0.78f, y - branch * 0.62f, paint);
            }
            canvas.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, radius * 0.12f, paint);
        paint.setStyle(Paint.Style.STROKE);
    }
}
