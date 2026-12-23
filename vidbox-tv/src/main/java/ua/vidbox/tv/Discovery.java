package ua.vidbox.tv;

import java.net.Inet4Address;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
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
 * Шукає кінотеатр у домашній мережі: спершу відомі адреси (остання вдала, Хата 192.168.3.200),
 * далі — перебір адрес підмережі на його порту.
 */
final class Discovery {

    interface Listener {
        void found(String base, Hello hello);

        void finished();
    }

    /** Хата (ноутбук-сервер) має постійну адресу. */
    static final String HATA = "http://192.168.3.200:" + Api.PORT;

    private final AtomicBoolean stopped = new AtomicBoolean();
    private final Set<String> seen = Collections.synchronizedSet(new HashSet<>());
    private ExecutorService pool;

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

        // 2) перебір підмережі
        for (InterfaceAddress ia : localNets()) {
            byte[] ip = ia.getAddress().getAddress();
            int prefix = ia.getNetworkPrefixLength();
            if (prefix < 20) continue;      // завелика мережа для перебору
            String p = (ip[0] & 255) + "." + (ip[1] & 255) + "." + (ip[2] & 255) + ".";
            for (int last = 1; last <= 254; last++) {
                if (last == (ip[3] & 255)) continue;
                final String base = "http://" + p + last + ":" + Api.PORT;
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
        } catch (InterruptedException ignored) {
        }
        App.main.post(() -> {
            if (!stopped.get()) l.finished();
        });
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
