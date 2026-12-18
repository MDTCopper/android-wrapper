package copper.wrapper.util;

import java.util.*;
import java.util.function.Consumer;

/** Minimal short/long CLI option parser ({@code -G path}, {@code --apk=path}, {@code -d}). */
public final class ArgParser {
    private final Map<String, Spec> shortOpts = new HashMap<>();
    private final Map<String, Spec> longOpts = new HashMap<>();

    public void option(String shortName, String longName, Consumer<String> onValue) {
        register(shortName, longName, new Spec(true, onValue, null));
    }

    public void flag(String shortName, String longName, Runnable onFlag) {
        register(shortName, longName, new Spec(false, null, onFlag));
    }

    private void register(String shortName, String longName, Spec spec) {
        if (shortName != null && !shortName.isEmpty())
            shortOpts.put(shortName, spec);
        if (longName != null && !longName.isEmpty())
            longOpts.put(longName, spec);
    }

    public void parse(String[] args) {
        if (args == null)
            return;
        for (int i = 0; i < args.length; i++) {
            String token = args[i];
            if (token == null || token.isEmpty())
                continue;

            if (token.startsWith("--")) {
                String body = token.substring(2);
                int eq = body.indexOf('=');
                String name = eq >= 0 ? body.substring(0, eq) : body;
                String inline = eq >= 0 ? body.substring(eq + 1) : null;
                Spec spec = longOpts.get(name);
                if (spec == null)
                    throw new IllegalArgumentException("Unknown option: --" + name);
                i = apply(spec, "--" + name, inline, args, i);
            } else if (token.startsWith("-") && token.length() > 1) {
                String body = token.substring(1);
                int eq = body.indexOf('=');
                String name = eq >= 0 ? body.substring(0, eq) : body;
                String inline = eq >= 0 ? body.substring(eq + 1) : null;
                Spec spec = shortOpts.get(name);
                if (spec == null)
                    throw new IllegalArgumentException("Unknown option: -" + name);
                i = apply(spec, "-" + name, inline, args, i);
            } else {
                throw new IllegalArgumentException("Unexpected argument: " + token);
            }
        }
    }

    private int apply(Spec spec, String label, String inline, String[] args, int index) {
        if (!spec.takesValue) {
            if (inline != null)
                throw new IllegalArgumentException("Flag does not accept a value: " + label);
            spec.onFlag.run();
            return index;
        }
        String value = inline;
        if (value == null) {
            if (index + 1 >= args.length)
                throw new IllegalArgumentException("Missing value for option: " + label);
            value = args[++index];
        }
        spec.onValue.accept(value);
        return index;
    }

    private static final class Spec {
        final boolean takesValue;
        final Consumer<String> onValue;
        final Runnable onFlag;

        Spec(boolean takesValue, Consumer<String> onValue, Runnable onFlag) {
            this.takesValue = takesValue;
            this.onValue = onValue;
            this.onFlag = onFlag;
        }
    }
}
