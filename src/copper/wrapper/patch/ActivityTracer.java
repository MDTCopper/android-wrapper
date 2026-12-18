package copper.wrapper.patch;

import java.util.*;

/**
 * Pure superclass-chain walker: starting from a launcher Activity descriptor, walks
 * {@code class -> superclass} until finding the direct subclass of {@code android.app.Activity}
 * (or a class already rewritten to extend {@code copper.wrapper.WrapperActivity}).
 */
public final class ActivityTracer {
    public static final String ACTIVITY_TYPE = "Landroid/app/Activity;";
    public static final String WRAPPER_ACTIVITY_TYPE = "Lcopper/wrapper/WrapperActivity;";

    private ActivityTracer() {}

    /**
     * Returns the full inheritance chain from {@code launcherClassName} up to (and including)
     * the direct subclass of {@code android.app.Activity}. The last element is the base class
     * whose superclass must be rewritten to {@code copper.wrapper.WrapperActivity}.
     */
    public static List<String> traceActivityChain(String launcherClassName, Map<String, String> superMap) {
        String cur = toDescriptor(launcherClassName);
        if (!superMap.containsKey(cur))
            throw new IllegalStateException("Launcher activity not found in DEX: " + launcherClassName);

        List<String> chain = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        while (cur != null && visited.add(cur)) {
            chain.add(cur);
            String sup = superMap.get(cur);
            if (ACTIVITY_TYPE.equals(sup) || WRAPPER_ACTIVITY_TYPE.equals(sup))
                return chain;
            cur = sup;
        }
        throw new IllegalStateException(
                "Launcher activity " + launcherClassName + " does not inherit from android.app.Activity");
    }

    public static String toDescriptor(String className) {
        return "L" + className.replace('.', '/') + ";";
    }

    public static String fromDescriptor(String desc) {
        return desc.substring(1, desc.length() - 1).replace('/', '.');
    }
}
