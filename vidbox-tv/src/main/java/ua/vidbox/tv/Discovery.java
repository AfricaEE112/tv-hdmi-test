package ua.vidbox.tv;

import android.content.Context;
import android.net.wifi.WifiManager;

import org.json.JSONObject;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Шукає VidBox у домашній мережі, як апка для телефона:
 * 1) відомі адреси (остання вдала, Хата 192.168.3.200);
 * 2) UDP-пакет «VIDBOX?» на всю мережу — сервер одразу відповідає;
 * 3) якщо роутер такі пакети ріже — перебір адрес підмережі на порту 8800.
 */
final class Discovery {

    interface Listener {
        void found(String base, Hello hello);

        void finished();
    }

    static final int DISCOVERY_PORT = 48800;
    /** Хата (ноутбук-сервер) має постійну адресу. */
    static final String HATA = "http://192.168.3.200:8800";

    private final Context ctx;
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final Set<String> seen = Collections.synchronizedSet(new HashSet<>());
    private ExecutorService pool;

    Discovery(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    void stop() {
        stopped.set(true);
        if (pool != null) pool.shutdownNow();
    }

    void start(List<String> known, Listener l) {
        pool = Executors.newFixedThreadPool(40);
        new Thread(() -> run(known, l), "discovery").start();
    }

    private void emit(String base, Hello h, Listener l) {
        if (stopped.get() || h == null) return;
        if (seen.add(base)) App.main.post(() -> {
            if (!stopped.get()) l.found(base, h);
        });
    }

    private void run(List<String> known, Listener l) {
        // 1) відомі адреси — паралельно, бо перебір нижче теж займе кілька секунд
        for (String k : known) {
            if (k == null || k.isEmpty()) continue;
            pool.execute(() -> emit(k, Api.hello(k, 1500), l));
        }

        // 2) широкомовний пакет
        Thread udp = new Thread(broadcast(l), "discovery-udp");
        udp.start();

        // 3) перебір підмережі
        for (InterfaceAddress ia : localNets()) {
            byte[] ip = ia.getAddress().getAddress();
            int prefix = ia.getNetworkPrefixLength();
            if (prefix < 20) continue;      // завелика мережа для перебору
            String p = (ip[0] & 255) + "." + (ip[1] & 255) + "." + (ip[2] & 255) + ".";
            for (int last = 1; last <= 254; last++) {
                if (last == (ip[3] & 255)) continue;
                final String base = "http://" + p + last + ":8800";
                try {
                    pool.execute(() -> {
                        if (!stopped.get()) emit(base, Api.hello(base, 900), l);
                    });
                } catch (Exception e) {
                    break;
                }
            }
        }
        pool.shutdown();
        try {
            pool.awaitTermination(25, TimeUnit.SECONDS);
            udp.join(4000);
        } catch (InterruptedException ignored) {
        }
        App.main.post(() -> {
            if (!stopped.get()) l.finished();
        });
    }

    private Runnable broadcast(Listener l) {
        return () -> {
            WifiManager.MulticastLock lock = null;
            try {
                WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    lock = wm.createMulticastLock("vidbox");
                    lock.acquire();
                }
            } catch (Throwable ignored) {
            }
            try (DatagramSocket s = new DatagramSocket()) {
                s.setBroadcast(true);
                s.setSoTimeout(400);
                byte[] msg = "VIDBOX?".getBytes("UTF-8");
                List<InetAddress> targets = new ArrayList<>();
                targets.add(InetAddress.getByName("255.255.255.255"));
                for (InterfaceAddress ia : localNets()) {
                    if (ia.getBroadcast() != null) targets.add(ia.getBroadcast());
                }
                long until = System.currentTimeMillis() + 3000, nextSend = 0;
                byte[] buf = new byte[1024];
                while (System.currentTimeMillis() < until && !stopped.get()) {
                    if (System.currentTimeMillis() >= nextSend) {
                        for (InetAddress t : targets) {
                            try {
                                s.send(new DatagramPacket(msg, msg.length, t, DISCOVERY_PORT));
                            } catch (Exception ignored) {
                            }
                        }
                        nextSend = System.currentTimeMillis() + 800;
                    }
                    try {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        s.receive(p);
                        Hello h = Hello.parse(new JSONObject(new String(p.getData(), 0, p.getLength(), "UTF-8")));
                        if ("VidBox".equals(h.app)) {
                            emit("http://" + p.getAddress().getHostAddress() + ":" + h.port, h, l);
                        }
                    } catch (SocketTimeoutException e) {
                        // чекаємо далі
                    } catch (Exception e) {
                        // чужий пакет
                    }
                }
            } catch (Exception ignored) {
                // широкомовні пакети заборонені — лишається перебір
            } finally {
                if (lock != null) {
                    try {
                        lock.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
        };
    }

    /** IPv4-адреси телевізора в локальних мережах (Wi-Fi чи кабель). */
    static List<InterfaceAddress> localNets() {
        List<InterfaceAddress> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (ia.getAddress() instanceof Inet4Address && !ia.getAddress().isLoopbackAddress()) out.add(ia);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static String myIp() {
        List<InterfaceAddress> n = localNets();
        return n.isEmpty() ? "" : n.get(0).getAddress().getHostAddress();
    }
}
