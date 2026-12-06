package com.cockpit406.diagnostic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/**
 * Témoins comme sur un tableau de bord : toujours visibles, gris quand ils sont éteints, en couleur quand ils s'allument.
 * Liaison LEXIA (vert), moteur froid (flocon bleu), défaut moteur (orange), batterie (vert si la tension est correcte, rouge sinon).
 */
public final class DashboardLights extends View {
    public static final int LINK = 0, COLD = 1, ENGINE = 2, BATTERY = 3, COUNT = 4;
    private static final int OFF = Color.rgb(58, 70, 76);
    public static final int GREEN = Color.rgb(90, 220, 110), RED = Color.rgb(255, 72, 60);
    private static final int[] LIT = {GREEN, SnowflakeView.ICE_BLUE, Color.rgb(255, 176, 40), RED};
    private static final String[] NAMES = {"Liaison LEXIA", "Moteur froid", "Défaut moteur", "Batterie"};

    public interface Listener { void tapped(int light); }

    private final boolean[] lit = new boolean[COUNT];
    private final int[] colors = LIT.clone();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Listener listener;

    public DashboardLights(Context context) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
        glow.setStyle(Paint.Style.FILL);
        setClickable(true);
        updateDescription();
    }

    public void setListener(Listener listener) { this.listener = listener; }

    public boolean isLit(int light) { return lit[light]; }

    public void set(int light, boolean on) { set(light, on, colors[light]); }

    /** Allume ou éteint un témoin avec sa couleur (le témoin batterie passe du vert au rouge). */
    public void set(int light, boolean on, int color) {
        if (lit[light] == on && colors[light] == color) return;
        lit[light] = on;
        colors[light] = color;
        updateDescription();
        invalidate();
    }

    public int color(int light) { return colors[light]; }

    private void updateDescription() {
        StringBuilder text = new StringBuilder("Témoins : ");
        for (int i = 0; i < COUNT; i++) {
            String state = !lit[i] ? " éteint" : i == BATTERY ? (colors[i] == RED ? " rouge, tension hors plage" : " vert, tension correcte") : " allumé";
            text.append(NAMES[i]).append(state).append(i + 1 < COUNT ? ", " : "");
        }
        setContentDescription(text);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP && listener != null && getWidth() > 0) {
            int index = Math.max(0, Math.min(COUNT - 1, (int) (event.getX() / (getWidth() / (float) COUNT))));
            playSoundEffect(android.view.SoundEffectConstants.CLICK);
            listener.tapped(index);
            return true;
        }
        return event.getAction() == MotionEvent.ACTION_DOWN || super.onTouchEvent(event);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cell = getWidth() / (float) COUNT;
        float size = Math.min(cell, getHeight()) * 0.78f;
        for (int i = 0; i < COUNT; i++) {
            float cx = cell * i + cell / 2, cy = getHeight() / 2f;
            float left = cx - size / 2, top = cy - size / 2;
            int color = lit[i] ? colors[i] : OFF;
            if (lit[i]) {
                glow.setColor(Color.argb(46, Color.red(color), Color.green(color), Color.blue(color)));
                canvas.drawCircle(cx, cy, size * 0.58f, glow);
            }
            stroke.setColor(color);
            fill.setColor(color);
            stroke.setStrokeWidth(Math.max(2f, size * 0.075f));
            switch (i) {
                case LINK: link(canvas, left, top, size); break;
                case COLD: snowflake(canvas, cx, cy, size); break;
                case ENGINE: engine(canvas, left, top, size); break;
                default: battery(canvas, left, top, size); break;
            }
        }
    }

    private float x(float left, float size, float u) { return left + u * size; }

    /** Prise diagnostic trapézoïdale avec ses broches. */
    private void link(Canvas c, float l, float t, float s) {
        path.reset();
        path.moveTo(x(l, s, .10f), x(t, s, .30f));
        path.lineTo(x(l, s, .90f), x(t, s, .30f));
        path.lineTo(x(l, s, .78f), x(t, s, .72f));
        path.lineTo(x(l, s, .22f), x(t, s, .72f));
        path.close();
        c.drawPath(path, stroke);
        float r = s * 0.045f;
        for (int k = 0; k < 4; k++) c.drawCircle(x(l, s, .27f + k * .153f), x(t, s, .45f), r, fill);
        for (int k = 0; k < 3; k++) c.drawCircle(x(l, s, .34f + k * .16f), x(t, s, .60f), r, fill);
    }

    /** Flocon à six branches. */
    private void snowflake(Canvas c, float cx, float cy, float s) {
        float arm = s * 0.44f, branch = arm * 0.32f;
        for (int k = 0; k < 6; k++) {
            double a = Math.PI / 3 * k - Math.PI / 2;
            float ex = cx + (float) Math.cos(a) * arm, ey = cy + (float) Math.sin(a) * arm;
            c.drawLine(cx, cy, ex, ey, stroke);
            float bx = cx + (float) Math.cos(a) * arm * 0.6f, by = cy + (float) Math.sin(a) * arm * 0.6f;
            for (int side = -1; side <= 1; side += 2) {
                double b = a + side * Math.PI / 4;
                c.drawLine(bx, by, bx + (float) Math.cos(b) * branch, by + (float) Math.sin(b) * branch, stroke);
            }
        }
    }

    /** Pictogramme « moteur » du témoin de diagnostic. */
    private void engine(Canvas c, float l, float t, float s) {
        float[][] p = {{.20f, .40f}, {.32f, .40f}, {.32f, .32f}, {.25f, .32f}, {.25f, .25f}, {.52f, .25f}, {.52f, .32f}, {.45f, .32f},
            {.45f, .40f}, {.68f, .40f}, {.75f, .48f}, {.83f, .48f}, {.83f, .40f}, {.92f, .40f}, {.92f, .74f}, {.83f, .74f},
            {.83f, .64f}, {.75f, .64f}, {.68f, .76f}, {.32f, .76f}, {.26f, .68f}, {.20f, .68f}};
        path.reset();
        path.moveTo(x(l, s, p[0][0]), x(t, s, p[0][1]));
        for (int k = 1; k < p.length; k++) path.lineTo(x(l, s, p[k][0]), x(t, s, p[k][1]));
        path.close();
        c.drawPath(path, stroke);
        c.drawLine(x(l, s, .08f), x(t, s, .46f), x(l, s, .08f), x(t, s, .64f), stroke);
        c.drawLine(x(l, s, .08f), x(t, s, .55f), x(l, s, .20f), x(t, s, .55f), stroke);
    }

    /** Batterie avec ses deux bornes, moins et plus. */
    private void battery(Canvas c, float l, float t, float s) {
        c.drawRect(x(l, s, .12f), x(t, s, .34f), x(l, s, .88f), x(t, s, .78f), stroke);
        c.drawRect(x(l, s, .22f), x(t, s, .24f), x(l, s, .36f), x(t, s, .34f), fill);
        c.drawRect(x(l, s, .64f), x(t, s, .24f), x(l, s, .78f), x(t, s, .34f), fill);
        c.drawLine(x(l, s, .22f), x(t, s, .55f), x(l, s, .38f), x(t, s, .55f), stroke);
        c.drawLine(x(l, s, .62f), x(t, s, .55f), x(l, s, .78f), x(t, s, .55f), stroke);
        c.drawLine(x(l, s, .70f), x(t, s, .47f), x(l, s, .70f), x(t, s, .63f), stroke);
    }
}
