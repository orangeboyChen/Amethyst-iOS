import com.nowcent.homelab.minecraftclient.performance.FrameWindow;

final class FrameWindowCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        FrameWindow window = new FrameWindow();
        long now = 0;
        check(!window.frame(now));
        // Reject time spent in a menu as well as ticks before the first frame.
        window.beforeTick(0);
        window.afterTick(700);
        window.reset();
        now = 90_000_000_000L;
        check(!window.frame(now));
        for (int i=0; i<300; ++i) {
            int ticks = i == 0 ? 10 : 0;
            for (int j=0; j<ticks; ++j) {
                window.beforeTick(now+j*1_000_000);
                window.afterTick(now+(j+1)*1_000_000);
            }
            now += i<285 ? 16_000_000L : 30_000_000L;
            check(window.frame(now) == (i == 299));
        }
        check(window.frames()==300 && window.averageMillis()==16.7);
        String report=window.report();
        check(report.contains("p95Ms=16.0 over60HzBudget=15 ticks=10 maxTicksPerFrame=10"));
        check(report.contains("tickMsPerFrame=0.03333") && report.contains("otherMsPerFrame=16.666"));
        window.restart(now);
        for (int i=1; i<=1024; ++i) check(window.frame(now+i*1000000) == (i==1024));
        check(window.report().contains("over60HzBudget=0 ticks=0 maxTicksPerFrame=0"));
        System.out.println("PASS frame budget, p95, tick bursts, menus and rollover");
    }
}
