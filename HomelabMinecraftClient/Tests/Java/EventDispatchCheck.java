import java.util.function.Consumer;
import net.neoforged.bus.api.*;
import static net.neoforged.bus.api.EventPriority.*;

public final class EventDispatchCheck {
    public static class Parent extends Event implements ICancellableEvent {}
    public static final class Child extends Parent {}
    public static final class Plain extends Event {}
    private static final StringBuilder trace = new StringBuilder();
    private static void require(boolean condition) {
        if (!condition) throw new AssertionError(trace.toString());
    }

    public static final class Hooks {
        @SubscribeEvent(priority = HIGHEST)
        public void cancel(Parent e) { trace.append('A'); e.setCanceled(true); }
        @SubscribeEvent(priority = HIGH)
        public void skipped(Child e) { throw new AssertionError("cancellation ignored"); }
        @SubscribeEvent(priority = NORMAL, receiveCanceled = true)
        public void recover(Parent e) { trace.append('B'); e.setCanceled(false); }
        @SubscribeEvent(priority = LOW)
        public void after(Child e) { trace.append('C'); }
        @SubscribeEvent public void plain(Plain e) { trace.append('D'); }
    }

    public static final class StaticHooks {
        @SubscribeEvent public static void plain(Plain e) { trace.append('S'); }
    }
    public static final class Receiver {
        int count;
        @SubscribeEvent public void plain(Plain e) { count++; }
    }
    public static final class Throwing {
        final RuntimeException marker = new RuntimeException();
        @SubscribeEvent public void plain(Plain e) { throw marker; }
    }

    // A warm lookup must return the current list, never an old listener
    // snapshot. Exercise both inherited invalidation and per-bus ownership.
    private static void testListOwnership() {
        IEventBus left = BusBuilder.builder().allowPerPhasePost().build();
        IEventBus right = BusBuilder.builder().allowPerPhasePost().build();
        Child child = new Child();
        left.post(child);
        right.post(LOW, child);
        int[] calls = new int[2];
        Consumer<Parent> parent = e -> calls[0]++;
        Consumer<Child> direct = e -> calls[1]++;
        left.addListener(LOW, Parent.class, parent);
        right.addListener(LOW, Child.class, direct);
        for (int i=0; i<256; ++i) {
            left.post(LOW, child);
            right.post(child);
        }
        require(calls[0] == 256 && calls[1] == 256);
        left.unregister(parent);
        left.post(child);
        right.post(LOW, child);
        require(calls[0] == 256 && calls[1] == 257);
        left.addListener(HIGH, Parent.class, parent);
        left.post(LOW, child);
        left.post(HIGH, child);
        right.unregister(direct);
        right.post(child);
        require(calls[0] == 257 && calls[1] == 257);
    }

    private static void testNestedPost() {
        IEventBus bus = BusBuilder.builder().build();
        StringBuilder calls = new StringBuilder();
        Consumer<Plain> later = e -> calls.append('L');
        Consumer<Plain> replacement = e -> calls.append('R');
        Consumer<Plain> swap = new Consumer<>() {
            public void accept(Plain event) {
                calls.append('S');
                bus.unregister(this);
                bus.unregister(later);
                bus.addListener(Plain.class, replacement);
                bus.post(new Plain());
            }
        };
        bus.addListener(HIGH, Plain.class, swap);
        bus.addListener(LOW, Plain.class, later);
        bus.post(new Plain());
        bus.post(new Plain());
        require("SRLR".contentEquals(calls));
    }

    public static void main(String[] args) {
        testListOwnership();
        testNestedPost();
        IEventBus bus = BusBuilder.builder().allowPerPhasePost().build();
        Child event = new Child();
        require(bus.post(event) == event && bus.post(LOW, event) == event);
        Hooks hooks = new Hooks();
        bus.register(hooks);
        bus.post(event);
        bus.post(new Plain());
        require("ABCD".contentEquals(trace));
        for (EventPriority phase : EventPriority.values()) bus.post(phase, event);
        require("ABCDABC".contentEquals(trace));
        bus.unregister(hooks);
        bus.post(event);
        bus.post(NORMAL, event);
        require("ABCDABC".contentEquals(trace));

        Consumer<Plain> late = e -> trace.append('F');
        Consumer<Plain> install = new Consumer<>() {
            public void accept(Plain e) {
                trace.append('E');
                bus.unregister(this);
                bus.addListener(Plain.class, late);
            }
        };
        bus.addListener(Plain.class, install);
        bus.post(new Plain());
        bus.post(new Plain());
        require("ABCDABCEF".contentEquals(trace));

        RuntimeException marker = new RuntimeException();
        IEventBus errors = BusBuilder.builder().setExceptionHandler((owner, e, listeners, at, ex) -> {
            require(at == 1 && listeners.length == 3 && ex == marker);
            trace.append('G');
        }).build();
        errors.addListener(HIGH, Plain.class, e -> {});
        errors.addListener(NORMAL, Plain.class, e -> { throw marker; });
        errors.addListener(LOW, Plain.class, e -> { throw new AssertionError(); });
        try { errors.post(new Plain()); throw new AssertionError(); }
        catch (RuntimeException ex) { require(ex == marker); }
        try { errors.post(LOW, event); throw new AssertionError(); }
        catch (IllegalStateException expected) { trace.append('H'); }

        IEventBus guarded = BusBuilder.builder().classChecker(type -> {
            if (type == Plain.class) throw new IllegalArgumentException();
        }).checkTypesOnDispatch().startShutdown().allowPerPhasePost().build();
        Plain p = new Plain();
        require(guarded.post(p) == p && guarded.post(HIGH, p) == p);
        guarded.start();
        try { guarded.post(p); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { trace.append('I'); }
        try { guarded.post(HIGH, p); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { trace.append('J'); }
        require("ABCDABCEFGHIJ".contentEquals(trace));
        IEventBus bindings = BusBuilder.builder().build();
        Receiver first = new Receiver(), second = new Receiver();
        bindings.register(StaticHooks.class);
        bindings.register(first);
        bindings.register(second);
        bindings.post(p);
        bindings.unregister(first);
        bindings.unregister(StaticHooks.class);
        bindings.post(p);
        require(first.count == 1 && second.count == 2 && trace.toString().endsWith("JS"));
        Throwing throwing = new Throwing();
        IEventBus failing = BusBuilder.builder().setExceptionHandler((owner, e, listeners, at, ex) ->
            require(at == 0 && ex == throwing.marker)).build();
        failing.register(throwing);
        try { failing.post(p); throw new AssertionError(); }
        catch (RuntimeException ex) { require(ex == throwing.marker); }
        System.out.println(trace);
    }
}
