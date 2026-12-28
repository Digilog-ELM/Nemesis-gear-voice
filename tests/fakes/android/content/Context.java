package android.content;

import android.content.res.AssetManager;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

public class Context {
    public static final int MODE_PRIVATE = 0;
    private static final Map<String, Object> values = new HashMap<String, Object>();

    public Context getApplicationContext() {
        return this;
    }

    public AssetManager getAssets() {
        return new AssetManager();
    }

    /** Preferences and their editor in one object. */
    public SharedPreferences getSharedPreferences(String name, int mode) {
        return (SharedPreferences) Proxy.newProxyInstance(Context.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class, SharedPreferences.Editor.class}, new InvocationHandler() {
                    @Override
                    public Object invoke(Object self, Method m, Object[] a) {
                        String n = m.getName();
                        if (n.equals("edit")) return self;
                        if (n.equals("apply")) return null;
                        if (n.equals("contains")) return values.containsKey(a[0]);
                        if (n.startsWith("get")) return values.containsKey(a[0]) ? values.get(a[0]) : a[1];
                        values.put((String) a[0], a[1]);
                        return self;
                    }
                });
    }
}
