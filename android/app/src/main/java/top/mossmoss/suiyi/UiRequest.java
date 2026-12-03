package top.mossmoss.suiyi;

import android.content.Context;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.os.Looper;

final class UiRequest {
    interface Work<T> {
        T run() throws Failure;
    }

    interface TranslationWork<T> {
        T run(TranslationTiming timing, CancellationSignal signal) throws Failure;
    }

    interface Result<T> {
        void accept(T value);
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Thread worker;
    private Runnable timeoutTask;
    private Runnable waitHint;
    private CancellationSignal networkCancel;
    private int generation;

    <T> void start(Work<T> work, Result<T> success, Result<Failure> failure, long timeoutMillis) {
        cancel();
        int operation = generation;
        timeoutTask = () -> {
            cancel();
            failure.accept(new Failure(R.string.request_timeout));
        };
        handler.postDelayed(timeoutTask, timeoutMillis);
        worker = new Thread(() -> {
            try {
                T value = work.run();
                handler.post(() -> complete(operation, () -> success.accept(value)));
            } catch (Failure exception) {
                handler.post(() -> complete(operation, () -> failure.accept(exception)));
            }
        }, "suiyi-request");
        worker.start();
    }

    <T> void startTranslation(String source, String model, TranslationWork<T> work,
                              Result<T> success, Result<Failure> failure, Runnable onWait) {
        TranslationTiming timing = TranslationTiming.of(source);
        CancellationSignal signal = new CancellationSignal();
        long started = SystemClock.elapsedRealtime();
        start(() -> work.run(timing, signal), value -> {
            logTranslation(model, timing, started, "ok");
            success.accept(value);
        }, error -> {
            logTranslation(model, timing, started, error.message == R.string.request_timeout ? "timeout" : "error");
            failure.accept(error);
        }, timing.timeoutMillis());
        networkCancel = signal;
        waitHint = onWait;
        handler.postDelayed(waitHint, TranslationTiming.WAIT_HINT_MS);
    }

    private static void logTranslation(String model, TranslationTiming timing, long started, String outcome) {
        if (model != null) {
            Log.i("SuiyiTranslation", "model=" + model + " chars=" + timing.characters()
                    + " lines=" + timing.lines() + " elapsedMs=" + (SystemClock.elapsedRealtime() - started)
                    + " limitMs=" + timing.timeoutMillis() + " " + outcome);
        }
    }

    boolean running() {
        return worker != null;
    }

    void cancel() {
        generation++;
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
        if (networkCancel != null) {
            networkCancel.cancel();
            networkCancel = null;
        }
        if (waitHint != null) {
            handler.removeCallbacks(waitHint);
            waitHint = null;
        }
        if (timeoutTask != null) {
            handler.removeCallbacks(timeoutTask);
            timeoutTask = null;
        }
    }

    private void complete(int operation, Runnable deliver) {
        if (operation != generation) {
            return;
        }
        cancel();
        deliver.run();
    }

    static class Failure extends Exception {
        private final int message;

        Failure(int message) {
            this.message = message;
        }

        String message(Context context) {
            return context.getString(message);
        }
    }
}
