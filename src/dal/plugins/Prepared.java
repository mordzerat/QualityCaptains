package dal.plugins;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** One snapshot with a game-thread deadline. Only the supplied pure function reaches a worker. */
public final class Prepared<T> {
    private final Supplier<T> computation;
    private Runnable cancel;
    private T result;

    public Prepared(boolean enabled, Supplier<T> computation) {
        this.computation = computation;
        if (enabled) cancel = Jobs.submit(computation, this::complete);
    }

    private void complete(T value) {
        result = value;
        cancel = null;
    }

    public boolean queued() {
        return cancel != null;
    }

    public boolean ready() {
        return result != null;
    }

    public T resolve() {
        if (result == null) {
            cancel();
            result = computation.get();
        }
        return result;
    }

    public void cancel() {
        if (cancel != null) cancel.run();
        cancel = null;
    }

    // Keep optional types out of public signatures and classes loaded on the fallback path.
    private static final class Jobs {
        static <T> Runnable submit(Supplier<T> task, Consumer<T> callback) {
            try {
                if (xcore.XCoreJobs.apiVersion() != 1) return null;
                var job = xcore.XCoreJobs.trySubmit(Captains_ModPlugin.ModID, task::get, callback,
                        failure -> callback.accept(null)).orElse(null);
                return job == null ? null : job::cancel;
            } catch (NoClassDefFoundError | NoSuchMethodError unavailable) {
                return null;
            }
        }
    }
}
