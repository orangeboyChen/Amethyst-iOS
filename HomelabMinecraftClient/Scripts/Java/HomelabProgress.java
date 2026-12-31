package net.neoforged.fml;

import java.util.IdentityHashMap;

// Bundled with the app's private FML copy. Sample active work, rather than
// logging tens of thousands of register-event callbacks on the game thread.
final class HomelabProgress {
    private static final IdentityHashMap<Thread, ModContainer> workers = new IdentityHashMap<>();
    private static String phase;
    private static boolean done;

    static synchronized void phase(String name) {
        if (done) return;
        if (phase == null) {
            Thread reporter = new Thread(HomelabProgress::report, "Launch progress");
            reporter.setDaemon(true);
            reporter.start();
        }
        phase = name;
        if (name.startsWith("Complete loading of ")) {
            done = true;
            workers.clear();
            System.err.println("[LaunchTask] done");
        }
    }

    static synchronized void active(ModContainer mod) {
        if (done) return;
        if (mod == null) workers.remove(Thread.currentThread());
        else workers.put(Thread.currentThread(), mod);
    }

    private static void report() {
        String last = "";
        try {
            for (int i = 0; i < 3600; i++) {
                synchronized (HomelabProgress.class) {
                    if (done) return;
                    String label = phase;
                    if (!workers.isEmpty()) {
                        var info = workers.values().iterator().next().getModInfo();
                        String name = info.getDisplayName();
                        if (name == null || name.isBlank()) name = info.getModId();
                        label += "|" + name.replace('\n',' ').replace('\r',' ');
                    }
                    if (!last.equals(label)) {
                        System.err.println("[LaunchTask] " + label);
                        last = label;
                    }
                }
                Thread.sleep(200);
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
