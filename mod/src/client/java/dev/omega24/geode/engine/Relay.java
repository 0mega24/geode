package dev.omega24.geode.engine;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.world.InteractionResult;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fabric keeps a listener for ever. So it gets a small stand-in, once, and the code behind that can
 * go and come. The first listener of new code takes the first place of the old one, and so on.
 */
public final class Relay<T> {
    private static final Map<Event<?>, Relay<?>> ALL = new HashMap<>();
    private final Event<T> event;
    private final List<Object[]> places = new ArrayList<>();
    private int used;

    private Relay(Event<T> event) {
        this.event = event;
    }

    @SuppressWarnings("unchecked")
    public static <T> Relay<T> of(Event<T> event) {
        return (Relay<T>) ALL.computeIfAbsent(event, Relay::new);
    }

    @SuppressWarnings("unchecked")
    public void register(T listener) {
        if (used < places.size()) {
            places.get(used++)[0] = listener;
            return;
        }
        Object[] place = {listener};
        places.add(place);
        used++;
        Class<?> type = listener.getClass().getInterfaces()[0];
        event.register(
                (T)
                        Proxy.newProxyInstance(
                                type.getClassLoader(),
                                new Class<?>[] {type},
                                (self, method, args) -> {
                                    if (method.getDeclaringClass() == Object.class) {
                                        return switch (method.getName()) {
                                            case "equals" -> self == args[0];
                                            case "hashCode" -> System.identityHashCode(self);
                                            default -> "Geode relay";
                                        };
                                    }
                                    Object now = place[0];
                                    if (now == null) return neutral(method, args);
                                    try {
                                        return method.invoke(now, args);
                                    } catch (InvocationTargetException e) {
                                        throw e.getCause();
                                    }
                                }));
    }

    static void clear() {
        for (Relay<?> relay : ALL.values()) {
            relay.used = 0;
            for (Object[] place : relay.places) place[0] = null;
        }
    }

    private static Object neutral(Method method, Object[] args) {
        Class<?> type = method.getReturnType();
        if (type == boolean.class) return true;
        if (type == InteractionResult.class) return InteractionResult.PASS;
        for (Object arg : args == null ? new Object[0] : args) if (type.isInstance(arg)) return arg;
        return null;
    }
}
