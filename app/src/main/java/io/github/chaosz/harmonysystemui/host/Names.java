package io.github.chaosz.harmonysystemui.host;

import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Read only explicitly named UI state on a verified build. Never traverse app-provided RemoteViews. */
final class Names {
    private Names() {}

    private static final Map<Class<?>, Map<String, Field>> FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Map<String, Method>> READERS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> IDS = new ConcurrentHashMap<>();
    private static final Object[] EMPTY = new Object[0];

    static Field field(Class<?> type, String name) {
        // Thousands of reads in a scrolling list. Only build the capturing lambda on a miss.
        Map<String, Field> fields = FIELDS.get(type);
        if (fields == null) fields = FIELDS.computeIfAbsent(type, ignored -> new ConcurrentHashMap<>());
        Field cached = fields.get(name);
        if (cached != null) return cached;
        return fields.computeIfAbsent(name, key -> {
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(key);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) { }
            }
            throw new IllegalStateException("Unknown field " + key);
        });
    }

    static Object get(Object owner, String name) {
        try {
            return field(owner.getClass(), name).get(owner);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean flag(Object owner, String name) {
        try { return field(owner.getClass(), name).getBoolean(owner); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    static int number(Object owner, String name) {
        try { return field(owner.getClass(), name).getInt(owner); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    static float decimal(Object owner, String name) {
        try { return field(owner.getClass(), name).getFloat(owner); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    static long longNumber(Object owner, String name) {
        try { return field(owner.getClass(), name).getLong(owner); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    static Object call(Object target, String method, Class<?>[] types, Object... values) {
        try {
            Method m = target.getClass().getMethod(method, types);
            m.setAccessible(true);
            return m.invoke(target, values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(method, e);
        }
    }

    static Object call(Object owner, String name) {
        Class<?> type = owner.getClass();
        try {
            Map<String, Method> methods = READERS.get(type);
            if (methods == null) methods = READERS.computeIfAbsent(type, ignored -> new ConcurrentHashMap<>());
            Method method = methods.get(name);
            if (method == null) {
                method = type.getMethod(name);
                method.setAccessible(true);
                methods.put(name, method);
            }
            return method.invoke(owner, EMPTY);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
    }

    // IDs belong to SystemUI, whose R class is deliberately absent from the module APK.
    @android.annotation.SuppressLint("DiscouragedApi")
    static int id(View root, String id) {
        Integer cached = IDS.get(id);
        int value = cached == null ? root.getResources().getIdentifier(id, "id", "com.android.systemui") : cached;
        if (value != 0 && cached == null) IDS.put(id, value);
        return value;
    }

    static View find(View root, String id) {
        int value = id(root, id);
        return value == 0 ? null : root.findViewById(value);
    }

    static String drawable(View root, int id) {
        if (id <= 0) return "";
        try {
            var r = root.getResources();
            if ("com.android.systemui".equals(r.getResourcePackageName(id))
                    && "drawable".equals(r.getResourceTypeName(id))) return r.getResourceEntryName(id);
        } catch (android.content.res.Resources.NotFoundException missing) { return ""; }
        return "";
    }
}
