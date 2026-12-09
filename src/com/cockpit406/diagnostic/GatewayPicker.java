package com.cockpit406.diagnostic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Passerelle Bluetooth PP406-LEXIA (08/12/2026) : fenêtre de réglage et recherche, communes à l'écran d'accueil
 * (première mise en route, sans LEXIA en câble) et au menu du diagnostic. Tablette ou smartphone : même chose.
 */
final class GatewayPicker {
    static final int REQUEST_SCAN = 19406;

    /** L'écran qui ouvre la fenêtre : message d'état et rafraîchissement après un choix. */
    interface Host { void status(String text); void refresh(); }

    private static final int WHITE = Color.rgb(238, 243, 244), MUTED = Color.rgb(154, 170, 176);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private GatewayPicker() {}

    private static int dp(Activity a, float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
    private static TextView text(Activity a, String value, int size, int color) {
        TextView t = new TextView(a); t.setText(value); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private static Button button(Activity a, String label, android.view.View.OnClickListener action) {
        Button b = new Button(a); b.setText(label); b.setAllCaps(false); b.setTextSize(14); b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(43, 57, 67)));
        b.setOnClickListener(action); return b;
    }

    static void showSettings(Activity a, Host host) {
        BleLexiaGateway g = BleLexiaGateway.get(a);
        LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(a, 22), dp(a, 8), dp(a, 22), dp(a, 4));
        body.addView(text(a, g.description(), 16, WHITE));
        TextView about = text(a, "La passerelle PP406-LEXIA (ESP32-S3) remplace le câble : la LEXIA se branche dessus en USB, "
            + "la tablette ou le smartphone lui parle en Bluetooth. Le câble USB reste prioritaire quand il est branché.\n\n"
            + "Deux appareils en même temps : le premier connecté à la passerelle commande la LEXIA, quel qu’il soit "
            + "(tablette ou smartphone) ; le second affiche les mêmes valeurs en miroir, sans rien commander. "
            + "Si le premier se déconnecte, le second prend la commande.\n\n"
            + "Aucune association Bluetooth à accepter : comme un câble, chaque appareil qui a PP406 se connecte tout seul "
            + "à la passerelle (version 1.2 et plus).", 14, MUTED);
        about.setPadding(0, dp(a, 12), 0, dp(a, 10)); body.addView(about);
        ScrollView scroll = new ScrollView(a); scroll.addView(body);
        final AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Passerelle Bluetooth LEXIA").setView(scroll).setNegativeButton("Fermer", null).create();
        body.addView(button(a, g.chosen() ? "Rechercher une autre passerelle" : "Rechercher la passerelle", v -> { dialog.dismiss(); scan(a, host); }),
            new LinearLayout.LayoutParams(-1, dp(a, 52)));
        if (g.chosen()) {
            Button forget = button(a, "Oublier cette passerelle", v -> { dialog.dismiss(); g.forget(); host.refresh(); });
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, dp(a, 52)); place.topMargin = dp(a, 6); body.addView(forget, place);
        }
        dialog.show();
    }

    /** À appeler depuis onRequestPermissionsResult ; vrai si la demande venait d'ici. */
    static boolean onPermissions(Activity a, Host host, int request, int[] results) {
        if (request != REQUEST_SCAN) return false;
        boolean all = results.length > 0;
        for (int r : results) all &= r == PackageManager.PERMISSION_GRANTED;
        if (all) { BleLexiaGateway.get(a).connect(); scan(a, host); }
        else host.status("Recherche Bluetooth refusée : autorise l’accès dans les réglages Android");
        return true;
    }

    static void scan(Activity a, Host host) {
        String[] needed = Build.VERSION.SDK_INT >= 31 ? new String[]{"android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"}
            : new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION};
        List<String> missing = new ArrayList<>();
        for (String permission : needed) if (a.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) missing.add(permission);
        if (!missing.isEmpty()) { a.requestPermissions(missing.toArray(new String[0]), REQUEST_SCAN); return; }
        android.bluetooth.BluetoothManager bluetooth = (android.bluetooth.BluetoothManager) a.getSystemService(Activity.BLUETOOTH_SERVICE);
        android.bluetooth.BluetoothAdapter adapter = bluetooth == null ? null : bluetooth.getAdapter();
        if (adapter == null) { host.status("Cet appareil n’a pas de Bluetooth"); return; }
        if (!adapter.isEnabled()) { a.startActivity(new Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)); return; }
        final android.bluetooth.le.BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { host.status("Recherche Bluetooth indisponible"); return; }
        final Map<String, String[]> found = new LinkedHashMap<>();
        final boolean[] over = {false};
        final android.bluetooth.le.ScanCallback callback = new android.bluetooth.le.ScanCallback() {
            @Override public void onScanResult(int type, android.bluetooth.le.ScanResult result) {
                if (!BleLexiaGateway.isGateway(result)) return;
                String address = result.getDevice().getAddress();
                String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
                synchronized (found) { found.put(address, new String[]{name == null ? "PP406-LEXIA" : name, address, result.getRssi() + " dBm"}); }
            }
            @Override public void onScanFailed(int error) { MAIN.post(() -> host.status("Recherche Bluetooth impossible (erreur " + error + ")")); }
        };
        // Sans filtre matériel (peu fiable sur certaines tablettes) : le tri est fait par BleLexiaGateway.isGateway.
        List<android.bluetooth.le.ScanFilter> filters = new ArrayList<>();
        android.bluetooth.le.ScanSettings settings = new android.bluetooth.le.ScanSettings.Builder().setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try { scanner.startScan(filters, settings, callback); } catch (RuntimeException e) { host.status("Recherche Bluetooth impossible : " + e.getMessage()); return; }
        final AlertDialog waiting = new AlertDialog.Builder(a).setTitle("Recherche de la passerelle…")
            .setMessage("Allume la passerelle PP406-LEXIA près de cet appareil (6 secondes)."
                + (Build.VERSION.SDK_INT < 31 ? "\n\nSur cette version d’Android, la localisation doit être activée pour trouver un appareil Bluetooth." : ""))
            .setNegativeButton("Annuler", null).create();
        waiting.setOnDismissListener(d -> { if (!over[0]) { over[0] = true; try { scanner.stopScan(callback); } catch (RuntimeException ignored) {} } });
        waiting.show();
        MAIN.postDelayed(() -> {
            if (over[0]) return;
            over[0] = true;
            try { scanner.stopScan(callback); } catch (RuntimeException ignored) {}
            waiting.dismiss();
            if (a.isFinishing()) return;
            final List<String[]> list;
            synchronized (found) { list = new ArrayList<>(found.values()); }
            if (list.isEmpty()) {
                new AlertDialog.Builder(a).setTitle("Aucune passerelle trouvée")
                    .setMessage("Vérifie que la passerelle est alimentée et à moins de quelques mètres." + (Build.VERSION.SDK_INT < 31 ? " Active aussi la localisation de cet appareil." : ""))
                    .setPositiveButton("Réessayer", (d, w) -> scan(a, host)).setNegativeButton("Fermer", null).show();
                return;
            }
            String[] labels = new String[list.size()];
            for (int i = 0; i < labels.length; i++) labels[i] = list.get(i)[0] + " · " + list.get(i)[1] + " · " + list.get(i)[2];
            new AlertDialog.Builder(a).setTitle("Choisir la passerelle").setItems(labels, (d, index) -> {
                String[] chosen = list.get(index);
                BleLexiaGateway.get(a).choose(chosen[1], chosen[0]);
                host.refresh();
                host.status("Connexion à la passerelle " + chosen[0] + "…");
            }).setNegativeButton("Annuler", null).show();
        }, 6000);
    }
}
