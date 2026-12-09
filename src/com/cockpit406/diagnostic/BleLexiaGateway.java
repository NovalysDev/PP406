package com.cockpit406.diagnostic;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Passerelle Bluetooth PP406-LEXIA (ESP32-S3, 08/12/2026) : la LEXIA est branchée en USB sur la passerelle, qui fait
 * tout le dialogue USB de VciUsbProtocol ; la tablette envoie une requête complète et reçoit une réponse complète,
 * soit un seul aller-retour Bluetooth par requête.
 *
 * Format (voir gateway.h du micrologiciel) : morceaux [drapeaux][octets] (bit0 premier, bit1 dernier) ;
 * message [type][numéro][contenu]. Appareil → passerelle : 0x01 échange (délai u32, relance u8, corps),
 * 0x02 remise à zéro, 0x03 état, 0x04 autoriser un autre appareil, 0x05 affichage (miroir). Passerelle → appareil :
 * 0x81 résultat (code, relances u16, durée USB u32 µs, données ou message), 0x82 occupée (écoulé u32, limite u32),
 * 0x83 état (LEXIA 0/1/2, rôle 1 commande / 2 affichage, autres appareils, version), 0x85 affichage relayé.
 *
 * Tablette + smartphone (1.1) : le premier appareil connecté commande la LEXIA ; l'autre affiche la même chose.
 */
@SuppressLint("MissingPermission")
public final class BleLexiaGateway {
    public static final UUID SERVICE = UUID.fromString("c0de4060-6f1a-4e2b-9d3c-5050343036a1");
    static final UUID RX = UUID.fromString("c0de4061-6f1a-4e2b-9d3c-5050343036a1");
    static final UUID TX = UUID.fromString("c0de4062-6f1a-4e2b-9d3c-5050343036a1");
    static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    /** Relance de la LEXIA occupée, faite par la passerelle (20 ms en câble direct). */
    public static final int POLL_MS = 5;
    static final int FIRST = 1, LAST = 2;
    static final int EXCHANGE = 0x01, RESET = 0x02, STATUS_REQUEST = 0x03, PAIRING = 0x04, DISPLAY = 0x05;
    static final int RESULT = 0x81, BUSY = 0x82, STATUS = 0x83, MIRROR = 0x85;
    static final int OK = 0, ROLE_CONTROL = 1, ROLE_DISPLAY = 2;

    public interface Listener { void changed(); }
    /** Affichage relayé depuis l'appareil qui commande (texte GatewayMirror). */
    public interface MirrorListener { void frame(String text); }

    private static BleLexiaGateway instance;
    public static synchronized BleLexiaGateway get(Context context) {
        if (instance == null) instance = new BleLexiaGateway(context.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Listener listener;
    private volatile MirrorListener mirrorListener;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic rx, tx;
    private volatile boolean connecting, connected, ready;
    private volatile int lexia = -1, mtu = 23, readAttempts, role, others;
    private volatile long bondingSince;
    private volatile String version = "", problem = "";
    private final Semaphore writeSlot = new Semaphore(1);
    private final ByteArrayOutputStream incoming = new ByteArrayOutputStream();
    private boolean incomingActive;
    private final Object requestLock = new Object(), pendingLock = new Object(), sendLock = new Object();
    private final BlockingQueue<String> display = new ArrayBlockingQueue<>(6);
    private Thread displaySender;
    private Pending pending;
    private int nextId;

    private BleLexiaGateway(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("lexia_gateway", Context.MODE_PRIVATE);
    }

    // ── État ─────────────────────────────────────────────────────────────────

    public void setListener(Listener listener) { this.listener = listener; }
    public void setMirrorListener(MirrorListener listener) { this.mirrorListener = listener; }
    private void changed() { Listener l = listener; if (l != null) l.changed(); }

    public String address() { return prefs.getString("address", ""); }
    public String name() { return prefs.getString("name", "PP406-LEXIA"); }
    public boolean chosen() { return !address().isEmpty(); }
    /** Passerelle connectée, appairée, LEXIA branchée dessus, et cet appareil la commande. */
    public boolean lexiaReady() { return ready && lexia == 1 && role != ROLE_DISPLAY; }
    /** État de la prise USB vu par la passerelle : -1 inconnu, 0 rien de détecté, 1 LEXIA prête, 2 appareil refusé. */
    public int lexiaState() { return ready ? lexia : -1; }
    /** Connecté en second : affiche ce que lit l'appareil qui commande, sans rien demander à la voiture. */
    public boolean displayOnly() { return ready && role == ROLE_DISPLAY; }
    /** Autres appareils connectés à la passerelle en même temps que celui-ci. */
    public int othersConnected() { return ready ? others : 0; }
    public boolean connected() { return ready; }
    public String version() { return version; }

    public String description() {
        if (!chosen()) return "Aucune passerelle choisie.";
        String head = name() + " · " + address() + "\n";
        if (!problem.isEmpty() && !ready) return head + problem;
        if (!ready) return head + (connecting || connected ? "Connexion Bluetooth en cours…" : "Pas connectée (passerelle éteinte ou trop loin).");
        return head + "Connectée" + (version.isEmpty() ? "" : " · " + version) + "\n"
            + (lexia == 1 ? "LEXIA branchée sur la passerelle : prête." : lexia == 2 ? "Appareil USB refusé : ce n’est pas une LEXIA 103A:F008." : "LEXIA non branchée sur la passerelle.") + "\n"
            + (role == ROLE_DISPLAY ? "Affichage seulement : l’autre appareil, connecté en premier, commande la LEXIA ; ses valeurs s’affichent ici en même temps."
               : "Cet appareil commande la LEXIA" + (others > 0 ? " · l’autre appareil connecté affiche les mêmes valeurs." : "."));
    }

    public String problem() { return problem; }

    /** Autorisations Android qui manquent pour trouver la passerelle (Bluetooth, ou localisation avant Android 12). */
    public static String[] missingPermissions(Context context) {
        String[] needed = Build.VERSION.SDK_INT >= 31 ? new String[]{"android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"}
            : new String[]{"android.permission.ACCESS_FINE_LOCATION"};
        java.util.List<String> missing = new java.util.ArrayList<>();
        for (String p : needed) if (context.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        return missing.toArray(new String[0]);
    }

    public static boolean permitted(Context context) {
        if (Build.VERSION.SDK_INT >= 31)
            return context.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
        return true;
    }

    private BluetoothAdapter adapter() {
        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        return manager == null ? null : manager.getAdapter();
    }

    public void choose(String address, String name) {
        disconnect();
        prefs.edit().putString("address", address).putString("name", name == null || name.isEmpty() ? "PP406-LEXIA" : name).apply();
        problem = "";
        connect();
    }

    public void forget() {
        disconnect();
        prefs.edit().remove("address").remove("name").apply();
        problem = "";
        changed();
    }

    // ── Connexion ────────────────────────────────────────────────────────────

    // ── Présence à l'écran (08/12/2026) : PP406 fermée ou en arrière-plan rend la passerelle. Sinon le smartphone
    // posé, app fermée, restait connecté en premier et gardait la commande : la tablette restait en affichage.
    private int screensShown;
    private final Runnable releaseTask = this::releaseIfHidden;

    /** Un écran de PP406 qui utilise la passerelle est affiché : connexion (ou recherche) tout de suite. */
    public synchronized void screenShown() {
        screensShown++;
        main.removeCallbacks(releaseTask);
        connect();
    }

    /** Cet écran n'est plus affiché : sans autre écran PP406 dans les 3 s, la passerelle est rendue à l'autre appareil. */
    public synchronized void screenHidden() {
        if (screensShown > 0) screensShown--;
        if (screensShown == 0) { main.removeCallbacks(releaseTask); main.postDelayed(releaseTask, 3000); }
    }

    /** Lecture en cours ou surveillance en arrière-plan : la liaison reste utile même sans écran. */
    private boolean wanted() { return screensShown > 0 || DiagnosticLease.held() || FaultMonitorService.active(); }

    private synchronized void releaseIfHidden() {
        if (screensShown > 0) return;
        if (wanted()) { main.postDelayed(releaseTask, 5000); return; }   // on attend la fin de la lecture
        stopFinding();
        if (gatt != null) { disconnect(); changed(); }
    }

    /** Se connecte à la passerelle choisie ; si aucune ne l'est encore, la cherche toute seule (sans effet si déjà connecté). */
    public synchronized void connect() {
        if (!wanted()) return;   // PP406 fermée : pas de reconnexion en arrière-plan
        if (!chosen()) { autoFind(); return; }
        if (gatt != null || !permitted(context)) return;
        BluetoothAdapter adapter = adapter();
        if (adapter == null || !adapter.isEnabled()) { problem = "Bluetooth de cet appareil éteint."; changed(); return; }
        BluetoothDevice device;
        try { device = adapter.getRemoteDevice(address()); }
        catch (IllegalArgumentException e) { problem = "Adresse de passerelle invalide."; changed(); return; }
        connecting = true; problem = ""; readAttempts = 0; bondingSince = 0; role = 0; others = 0;
        gatt = Build.VERSION.SDK_INT >= 23 ? device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE) : device.connectGatt(context, false, callback);
        changed();
    }

    // ── Recherche automatique (08/12/2026) : « si ça détecte la LEXIA connectée en Bluetooth, ça marche comme si le
    // câble était branché ». Sans passerelle choisie, une recherche de 8 s repart à chaque attente de la LEXIA ;
    // la première passerelle PP406-LEXIA qui répond est retenue (seule une passerelle qui accepte cet appareil sert).
    private boolean finding;
    private long findingSince;
    private android.bluetooth.le.ScanCallback finder;

    private synchronized void autoFind() {
        if (finding && System.currentTimeMillis() - findingSince > 10000) stopFinding();
        if (chosen() || finding || missingPermissions(context).length > 0) return;
        BluetoothAdapter adapter = adapter();
        if (adapter == null || !adapter.isEnabled()) return;
        android.bluetooth.le.BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) return;
        android.bluetooth.le.ScanCallback callback = new android.bluetooth.le.ScanCallback() {
            @Override public void onScanResult(int type, android.bluetooth.le.ScanResult result) {
                seen(result);
                if (isGateway(result)) main.post(() -> found(this, result));
            }
        };
        // Sans filtre matériel : sur certaines tablettes, le filtre du Bluetooth sur un identifiant 128 bits ne laisse
        // rien passer. On trie donc soi-même (identifiant du service ou nom PP406-LEXIA).
        java.util.List<android.bluetooth.le.ScanFilter> filters = new java.util.ArrayList<>();
        android.bluetooth.le.ScanSettings settings = new android.bluetooth.le.ScanSettings.Builder()
            .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try { scanner.startScan(filters, settings, callback); } catch (RuntimeException e) { return; }
        finder = callback; finding = true; findingSince = System.currentTimeMillis();
        main.postDelayed(this::stopFinding, 8000);
    }

    /** Annonce d'une passerelle PP406-LEXIA : identifiant du service, ou nom. */
    public static boolean isGateway(android.bluetooth.le.ScanResult result) {
        android.bluetooth.le.ScanRecord record = result.getScanRecord();
        if (record == null) return false;
        java.util.List<android.os.ParcelUuid> uuids = record.getServiceUuids();
        if (uuids != null && uuids.contains(new android.os.ParcelUuid(SERVICE))) return true;
        String name = record.getDeviceName();
        return name != null && name.startsWith("PP406-LEXIA");
    }

    private int seenLogged;
    /** Journal Android (étiquette PP406) : les 40 premiers appareils Bluetooth vus, pour le dépannage. */
    private void seen(android.bluetooth.le.ScanResult result) {
        if (seenLogged >= 40) return;
        seenLogged++;
        android.bluetooth.le.ScanRecord record = result.getScanRecord();
        android.util.Log.i("PP406", "Bluetooth vu : " + result.getDevice().getAddress() + " · " + (record == null ? "?" : record.getDeviceName())
            + " · " + result.getRssi() + " dBm · " + (record == null ? "" : record.getServiceUuids()) + (isGateway(result) ? " · PASSERELLE" : ""));
    }

    private synchronized void found(android.bluetooth.le.ScanCallback from, android.bluetooth.le.ScanResult result) {
        if (!finding || from != finder) return;
        stopFinding();
        if (chosen()) return;
        String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
        choose(result.getDevice().getAddress(), name);
    }

    private synchronized void stopFinding() {
        if (!finding) return;
        finding = false;
        BluetoothAdapter adapter = adapter();
        try { if (adapter != null && adapter.getBluetoothLeScanner() != null) adapter.getBluetoothLeScanner().stopScan(finder); }
        catch (RuntimeException ignored) {}
        finder = null;
    }

    public synchronized void disconnect() {
        BluetoothGatt g = gatt;
        gatt = null;
        connecting = connected = ready = false; lexia = -1; role = 0; others = 0;
        if (g != null) { try { g.disconnect(); } catch (RuntimeException ignored) {} try { g.close(); } catch (RuntimeException ignored) {} }
        fail("Liaison Bluetooth fermée");
        main.removeCallbacksAndMessages(null);
    }

    private synchronized void lost(BluetoothGatt g, String why) {
        if (g != gatt) { try { g.close(); } catch (RuntimeException ignored) {} return; }
        gatt = null;
        try { g.close(); } catch (RuntimeException ignored) {}
        boolean wasReady = ready;
        connecting = connected = ready = false; lexia = -1; role = 0; others = 0;
        if (why != null) problem = why;
        fail("Liaison Bluetooth perdue avec la passerelle");
        changed();
        // Reconnexion automatique tant que la passerelle reste choisie.
        main.postDelayed(this::connect, wasReady ? 1000 : 3000);
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connected = true;
                // Latence : intervalle de connexion le plus court accepté par la tablette, puis paquets de 247 octets.
                g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH);
                if (!g.requestMtu(247)) g.discoverServices();
            } else {
                lost(g, status == 19 || status == 22 ? "La passerelle a coupé la liaison : nouvelle connexion automatique."
                    : status == 133 || status == 8 ? "Passerelle hors de portée ou éteinte." : null);
            }
        }
        @Override public void onMtuChanged(BluetoothGatt g, int value, int status) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value;
            g.discoverServices();
        }
        @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
            BluetoothGattService service = g.getService(SERVICE);
            if (status != BluetoothGatt.GATT_SUCCESS || service == null || service.getCharacteristic(RX) == null || service.getCharacteristic(TX) == null) {
                problem = "Cet appareil n’est pas une passerelle PP406-LEXIA.";
                g.disconnect();
                return;
            }
            rx = service.getCharacteristic(RX);
            tx = service.getCharacteristic(TX);
            rx.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
            // Lecture chiffrée : la première fois, Android appaire la tablette avec la passerelle.
            if (!g.readCharacteristic(tx)) main.postDelayed(() -> retryRead(g), 1000);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            versionRead(g, c, c.getValue(), status);
        }
        @Override public void onCharacteristicRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
            versionRead(g, c, value, status);
        }
        @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            if (!CCCD.equals(d.getUuid())) return;
            if (status != BluetoothGatt.GATT_SUCCESS) { g.disconnect(); return; }
            connecting = false; ready = true; problem = "";
            writeSlot.drainPermits(); writeSlot.release();
            // Latence : Android 7 (tablette P028) repasse tout seul à 50 ms entre deux échanges juste après la connexion ;
            // on redemande le plus rapide (11,25 à 15 ms) une fois la liaison prête, puis 2 et 5 s après.
            fast(g); main.postDelayed(() -> fast(g), 2000); main.postDelayed(() -> fast(g), 5000);
            changed();
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            writeSlot.release();
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            if (TX.equals(c.getUuid())) piece(c.getValue());
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            if (TX.equals(c.getUuid())) piece(value);
        }
    };

    private void versionRead(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value, int status) {
        if (!TX.equals(c.getUuid())) return;
        if (status != BluetoothGatt.GATT_SUCCESS) {
            // Première fois : Android négocie l'appairage (fenêtre « Associer ? » sur certains téléphones) ; on attend
            // jusqu'à 60 s tant qu'il est en cours, puis 8 nouvelles lectures.
            boolean bonding = g.getDevice().getBondState() == BluetoothDevice.BOND_BONDING;
            long now = System.currentTimeMillis();
            if (bonding && bondingSince == 0) bondingSince = now;
            if ((bonding && now - bondingSince < 60000) || readAttempts++ < 8) { main.postDelayed(() -> retryRead(g), 1500); return; }
            problem = "Passerelle muette : si elle est en version 1.1, il faut la mettre en 1.2 (sans association). Nouvel essai automatique.";
            g.disconnect();
            return;
        }
        if (value != null) version = new String(value, StandardCharsets.UTF_8);
        g.setCharacteristicNotification(tx, true);
        BluetoothGattDescriptor cccd = tx.getDescriptor(CCCD);
        if (cccd == null) { g.disconnect(); return; }
        if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        else { cccd.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE); g.writeDescriptor(cccd); }
    }

    private void fast(BluetoothGatt g) {
        if (g != gatt || !ready) return;
        try { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH); } catch (RuntimeException ignored) {}
    }

    private void retryRead(BluetoothGatt g) {
        if (g != gatt || tx == null) return;
        if (!g.readCharacteristic(tx) && readAttempts++ < 8) main.postDelayed(() -> retryRead(g), 1500);
    }

    // ── Réception ────────────────────────────────────────────────────────────

    private void piece(byte[] data) {
        if (data == null || data.length < 1) return;
        byte[] message = null;
        synchronized (incoming) {
            int flags = data[0];
            if ((flags & FIRST) != 0) { incoming.reset(); incomingActive = true; }
            if (!incomingActive) return;
            incoming.write(data, 1, data.length - 1);
            if ((flags & LAST) != 0) { incomingActive = false; message = incoming.toByteArray(); }
        }
        if (message != null && message.length >= 2) handle(message);
    }

    static long u32(byte[] m, int at) { return (m[at] & 255L) | (m[at + 1] & 255L) << 8 | (m[at + 2] & 255L) << 16 | (m[at + 3] & 255L) << 24; }

    private void handle(byte[] m) {
        int type = m[0] & 255, id = m[1] & 255;
        if (type == STATUS && m.length >= 5) {
            int before = lexia, beforeRole = role, beforeOthers = others;
            lexia = m[2] & 255;
            role = m[3] & 255;
            others = m[4] & 255;
            version = new String(m, 5, m.length - 5, StandardCharsets.UTF_8);
            synchronized (pendingLock) { if (pending != null && pending.reset && pending.id == id) { pending.code = OK; pending.done.countDown(); pending = null; } }
            if (before != lexia || beforeRole != role || beforeOthers != others) changed();
        } else if (type == MIRROR) {
            MirrorListener l = mirrorListener;
            if (l != null) try { l.frame(new String(m, 2, m.length - 2, StandardCharsets.UTF_8)); } catch (RuntimeException ignored) {}
        } else if (type == RESULT && m.length >= 9) {
            synchronized (pendingLock) {
                Pending p = pending;
                if (p == null || p.id != id) return;
                p.code = m[2] & 255;
                p.polls = (m[3] & 255) | (m[4] & 255) << 8;
                p.usbMicros = u32(m, 5);
                p.data = new byte[m.length - 9];
                System.arraycopy(m, 9, p.data, 0, p.data.length);
                pending = null;
                p.done.countDown();
            }
        } else if (type == BUSY && m.length >= 10) {
            Pending p;
            synchronized (pendingLock) { p = pending; }
            if (p != null && p.id == id && p.busy != null) {
                try { p.busy.update(u32(m, 2), u32(m, 6)); } catch (RuntimeException ignored) {}
            }
        }
    }

    private void fail(String why) {
        synchronized (pendingLock) {
            if (pending != null) { pending.error = why; pending.done.countDown(); pending = null; }
        }
    }

    // ── Envoi ────────────────────────────────────────────────────────────────

    static final class Pending {
        final boolean reset;
        final VciUsbProtocol.Busy busy;
        final CountDownLatch done = new CountDownLatch(1);
        int id, code = -1, polls;
        long usbMicros = -1;
        byte[] data = new byte[0];
        String error;
        Pending(boolean reset, VciUsbProtocol.Busy busy) { this.reset = reset; this.busy = busy; }
    }

    private void send(int type, int id, byte[] payload) throws IOException {
        synchronized (sendLock) { sendWhole(type, id, payload); }
    }

    private void sendWhole(int type, int id, byte[] payload) throws IOException {
        byte[] message = new byte[2 + payload.length];
        message[0] = (byte) type; message[1] = (byte) id;
        System.arraycopy(payload, 0, message, 2, payload.length);
        int chunk = Math.max(19, Math.min(512, mtu - 3 - 1));
        for (int offset = 0; offset < message.length; ) {
            int n = Math.min(chunk, message.length - offset);
            byte[] piece = new byte[n + 1];
            piece[0] = (byte) ((offset == 0 ? FIRST : 0) | (offset + n == message.length ? LAST : 0));
            System.arraycopy(message, offset, piece, 1, n);
            write(piece);
            offset += n;
        }
    }

    private void write(byte[] piece) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try { if (!writeSlot.tryAcquire(2, TimeUnit.SECONDS)) throw new IOException("Passerelle Bluetooth muette (écriture bloquée)"); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Lecture interrompue", e); }
            BluetoothGatt g = gatt;
            BluetoothGattCharacteristic c = rx;
            if (g == null || c == null || !ready) { writeSlot.release(); throw new IOException("Liaison Bluetooth perdue avec la passerelle"); }
            boolean sent;
            if (Build.VERSION.SDK_INT >= 33) sent = g.writeCharacteristic(c, piece, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == android.bluetooth.BluetoothStatusCodes.SUCCESS;
            else synchronized (this) { c.setValue(piece); c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE); sent = g.writeCharacteristic(c); }
            if (sent) return;
            writeSlot.release();
            if (attempt >= 20) throw new IOException("Écriture Bluetooth refusée par Android");
            try { Thread.sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Lecture interrompue", e); }
        }
    }

    private Pending request(int type, byte[] payload, long timeoutMs, VciUsbProtocol.Busy busy) throws IOException {
        synchronized (requestLock) {
            if (!ready) throw new IOException("Liaison Bluetooth perdue avec la passerelle");
            Pending p = new Pending(type == RESET, busy);
            synchronized (pendingLock) { nextId = nextId % 255 + 1; p.id = nextId; pending = p; }
            try { send(type, p.id, payload); }
            catch (IOException e) { synchronized (pendingLock) { if (pending == p) pending = null; } throw e; }
            boolean done;
            try { done = p.done.await(timeoutMs, TimeUnit.MILLISECONDS); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("Lecture interrompue", e); }
            if (!done) {
                synchronized (pendingLock) { if (pending == p) pending = null; }
                throw new IOException("Pas de réponse de la passerelle Bluetooth (délai dépassé)");
            }
            if (p.error != null) throw new IOException(p.error);
            return p;
        }
    }

    /** « Autoriser un autre appareil » : ouvre l'appairage de la passerelle pendant 2 minutes (comme BOOT). */
    public void openPairing() throws IOException {
        Pending p = request(PAIRING, new byte[0], 3000, null);
        if (p.code != OK) throw new IOException(new String(p.data, StandardCharsets.UTF_8));
    }

    /**
     * Appareil qui commande : envoie l'affichage (GatewayMirror) pour l'autre appareil connecté. Jamais bloquant :
     * rien n'est envoyé sans autre appareil, et si la file est pleine le plus ancien message est abandonné.
     */
    public void publishDisplay(String text) {
        if (!ready || role != ROLE_CONTROL || others == 0 || text == null) return;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > 1024) return;
        while (!display.offer(text)) display.poll();
        synchronized (display) {
            if (displaySender != null && displaySender.isAlive()) return;
            displaySender = new Thread(() -> {
                try {
                    for (;;) {
                        String next = display.poll(30, TimeUnit.SECONDS);
                        if (next == null) { synchronized (display) { if (display.isEmpty()) { displaySender = null; return; } } continue; }
                        if (!ready || role != ROLE_CONTROL || others == 0) continue;
                        try { send(DISPLAY, 0, next.getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) {}
                    }
                } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }, "PP406-miroir");
            displaySender.setDaemon(true);
            displaySender.start();
        }
    }

    /** Nouvelle liaison pour une session : remise à zéro dans la passerelle, comme un nouveau VciUsbProtocol. */
    public Channel open(int deadlineMs, VciUsbProtocol.Busy busy) throws IOException {
        if (!ready) throw new IOException("Passerelle Bluetooth non connectée");
        if (role == ROLE_DISPLAY) throw new IOException("Affichage seulement : la LEXIA est commandée par l’autre appareil, connecté en premier à la passerelle");
        Pending p = request(RESET, new byte[0], 3000, null);
        if (p.code != OK) throw new IOException(new String(p.data, StandardCharsets.UTF_8));
        if (lexia != 1) throw new IOException("Pas de réponse USB : LEXIA non branchée sur la passerelle");
        return new Channel(deadlineMs, busy);
    }

    /** Une session sur la passerelle : mêmes règles que VciUsbProtocol (une erreur = liaison à remettre à zéro). */
    public final class Channel implements LexiaChannel {
        private final int deadlineMs;
        private final VciUsbProtocol.Busy busy;
        private volatile boolean recoveryRequired;
        private volatile int busyPolls;
        private volatile long usbNanos = -1;

        Channel(int deadlineMs, VciUsbProtocol.Busy busy) { this.deadlineMs = deadlineMs; this.busy = busy; }

        @Override public byte[] exchange(byte[] body) throws IOException {
            if (recoveryRequired) throw new IOException("Liaison non synchronisée · réinitialiser le Lexia avant une nouvelle commande");
            try { return transact(body); }
            catch (IOException e) { recoveryRequired = true; throw e; }
        }

        private byte[] transact(byte[] body) throws IOException {
            if (body.length < 20 || body.length > 8192) throw new IllegalArgumentException("Body size");
            long limit = VciUsbProtocol.limitFor(body, deadlineMs);
            byte[] payload = new byte[5 + body.length];
            payload[0] = (byte) limit; payload[1] = (byte) (limit >> 8); payload[2] = (byte) (limit >> 16); payload[3] = (byte) (limit >> 24);
            payload[4] = (byte) POLL_MS;
            System.arraycopy(body, 0, payload, 5, body.length);
            Pending p = request(EXCHANGE, payload, limit + 5000, busy);
            busyPolls = p.polls;
            usbNanos = p.usbMicros < 0 ? -1 : p.usbMicros * 1000;
            if (p.code != OK) throw new IOException(new String(p.data, StandardCharsets.UTF_8));
            return p.data;
        }

        @Override public boolean needsRecovery() { return recoveryRequired; }
        @Override public int lastBusyPolls() { return busyPolls; }
        @Override public long lastGatewayUsbNanos() { return usbNanos; }
    }
}
