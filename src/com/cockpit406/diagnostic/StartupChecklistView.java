package com.cockpit406.diagnostic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import java.util.List;

/** Liste « organe ……… OK / erreur » en petit, dans la zone entre les deux compteurs. */
public final class StartupChecklistView extends View {
    private static final int TITLE = Color.rgb(200, 214, 220), LABEL = Color.rgb(190, 204, 210), DIM = Color.rgb(84, 100, 108),
        VALUE = Color.rgb(140, 158, 166), OK = Color.rgb(216, 255, 25), AMBER = Color.rgb(255, 188, 82), RED = Color.rgb(255, 90, 80);
    private final StartupChecklist checklist;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), leader = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    /** Raison pour laquelle le contrôle ne s'applique pas à cette voiture, ou null. */
    private String outOfScope;
    /** Géométrie du dernier dessin et ordonnée du dernier appui : sert à savoir quelle ligne a été touchée. */
    private float drawnPad = -1, drawnRow = -1, touchY = -1;

    public StartupChecklistView(Context context, StartupChecklist checklist) {
        super(context);
        this.checklist = checklist;
        density = context.getResources().getDisplayMetrics().scaledDensity;
        // Semi-gras depuis le 07/12/2026 : le trait fin ne se lisait pas en roulant.
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        leader.setColor(DIM);
        setClickable(true);
        setContentDescription("Contrôle au démarrage : toucher pour le détail");
    }

    /** Voiture sans V6 ES9J4 : le contrôle n'affiche qu'une mention discrète. */
    public void setOutOfScope(String reason) {
        if (reason == null ? outOfScope == null : reason.equals(outOfScope)) return;
        outOfScope = reason;
        setContentDescription(reason == null ? "Contrôle au démarrage : toucher pour le détail" : "Contrôle au démarrage réservé au V6 3.0 ES9J4");
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) touchY = event.getY();
        return super.onTouchEvent(event);
    }

    /**
     * Ligne touchée au dernier appui, si son statut est affiché et qu'elle porte au moins un défaut ; sinon null
     * (08/12/2026 : toucher « Batterie · fugitif » doit ouvrir ce défaut, pas seulement la liste).
     * Un appui tout près d'une ligne voisine en défaut la retient aussi : les lignes sont petites en roulant.
     */
    public StartupChecklist.Item touchedFaultItem() {
        if (outOfScope != null || drawnRow <= 0 || touchY < 0) return null;
        float position = StartupChecklist.linePosition(touchY, drawnPad, drawnRow);
        int index = (int) Math.floor(position);
        float inside = position - index;
        StartupChecklist.Item item = faultAt(index);
        if (item != null) return item;
        if (inside < 0.4f) return faultAt(index - 1);
        if (inside > 0.6f) return faultAt(index + 1);
        return null;
    }

    private StartupChecklist.Item faultAt(int index) {
        List<StartupChecklist.Item> lines = checklist.lines();
        if (index < 0 || index >= lines.size()) return null;
        StartupChecklist.Item item = lines.get(index);
        if (checklist.visibleStatus(index, SystemClock.elapsedRealtime()) == StartupChecklist.Status.WAITING || item.faults().isEmpty()) return null;
        return item;
    }

    private static int color(StartupChecklist.Status status) {
        switch (status) {
            case OK: return OK;
            case ERROR: return RED;
            case FUGITIVE: case UNKNOWN: return AMBER;
            default: return DIM;
        }
    }

    /**
     * Réduit la taille si la ligne la plus longue (libellé, pointillés, valeur la plus large, « erreur ») déborde de la
     * colonne. La place de la valeur est réservée avec « 0000 mbar » pour que la taille ne change pas quand une valeur arrive.
     */
    private float fitWidth(List<StartupChecklist.Item> lines, float size, float width, float pad) {
        if (width <= 0) return size;
        text.setTextSize(size);
        float widest = 0, status = 0;
        for (StartupChecklist.Item item : lines) widest = Math.max(widest, text.measureText(item.label));
        text.setFakeBoldText(true);
        for (String w : new String[]{"erreur", "fugitif", "OK"}) status = Math.max(status, text.measureText(w));
        text.setFakeBoldText(false);
        text.setTextSize(size * 0.86f);
        float value = text.measureText("1000 mbar");
        float need = 2 * pad + widest + value + status + 20 * density;
        return need > width ? size * width / need : size;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now = SystemClock.elapsedRealtime();
        List<StartupChecklist.Item> lines = checklist.lines();
        float width = getWidth(), height = getHeight();
        float pad = 4 * density;
        // Plus grand depuis le 07/12/2026 (12,5 → 18 au plus) tant que la hauteur et la largeur de la colonne le permettent.
        float row = Math.min(27 * density, (height - pad) / (lines.size() + 1.4f));
        float size = Math.min(18f * density, row * 0.78f);
        size = fitWidth(lines, size, width, pad);
        drawnPad = pad; drawnRow = row;

        text.setTextSize(size * 1.05f);
        text.setFakeBoldText(true);
        text.setColor(TITLE);
        text.setTextAlign(Paint.Align.CENTER);
        if (outOfScope != null) {
            canvas.drawText("Contrôle au démarrage", width / 2, pad + row * 0.9f, text);
            text.setFakeBoldText(false);
            text.setTextSize(size);
            text.setColor(VALUE);
            canvas.drawText("Réservé au V6 3.0 ES9J4", width / 2, pad + row * 2.4f, text);
            text.setColor(DIM);
            canvas.drawText("calculateur Bosch MP7.0", width / 2, pad + row * 3.4f, text);
            canvas.drawText("toucher pour le détail", width / 2, pad + row * 4.6f, text);
            return;
        }
        canvas.drawText(checklist.title(now), width / 2, pad + row * 0.9f, text);
        text.setFakeBoldText(false);

        int checking = checklist.checkingIndex(now);
        // Sans calculateur identifié : « … » sur toutes les lignes pendant 20 s, puis « N/C » (non connecté).
        boolean searching = checklist.searching(now), offline = checklist.notConnected(now);
        float statusWidth = 0;
        text.setTextSize(size);
        for (String w : new String[]{"erreur", "fugitif", "OK", "N/C"}) statusWidth = Math.max(statusWidth, text.measureText(w));
        for (int i = 0; i < lines.size(); i++) {
            StartupChecklist.Item item = lines.get(i);
            float y = pad + row * (i + 2.15f);
            StartupChecklist.Status status = checklist.visibleStatus(i, now);
            boolean revealed = status != StartupChecklist.Status.WAITING;
            boolean current = i == checking || searching;
            text.setTextSize(size);
            text.setTextAlign(Paint.Align.LEFT);
            text.setColor(revealed || current || offline ? LABEL : DIM);
            canvas.drawText(item.label, pad, y, text);
            float labelEnd = pad + text.measureText(item.label) + 4 * density;

            float right = width - pad;
            String word = "";
            if (revealed) word = StartupChecklist.word(status);
            else if (current) {
                int dots = (int) ((now / 250 + (searching ? i : 0)) % 4);
                word = dots == 0 ? "" : ".  .  .".substring(0, dots * 3 - 2);
            }
            else if (offline) word = "N/C";
            text.setTextAlign(Paint.Align.RIGHT);
            text.setColor(revealed ? color(status) : offline ? AMBER : LABEL);
            text.setFakeBoldText(revealed || offline);
            canvas.drawText(word, right, y, text);
            text.setFakeBoldText(false);
            float statusStart = right - statusWidth - 4 * density;

            String value = revealed ? item.value() : "";
            float leaderEnd = statusStart;
            if (!value.isEmpty()) {
                text.setTextSize(size * 0.86f);
                text.setColor(VALUE);
                canvas.drawText(value, statusStart, y, text);
                leaderEnd = statusStart - text.measureText(value) - 4 * density;
            }
            if (revealed || current || offline) {
                leader.setColor(revealed ? DIM : Color.rgb(60, 74, 80));
                float step = 4 * density;
                for (float x = labelEnd; x < leaderEnd - step / 2; x += step) canvas.drawCircle(x, y - size * 0.22f, Math.max(1f, 0.9f * density), leader);
            }
        }
        if (checklist.animating(now)) postInvalidateDelayed(60);
    }
}
