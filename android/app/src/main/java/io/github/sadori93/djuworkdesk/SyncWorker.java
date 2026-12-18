package io.github.sadori93.djuworkdesk;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

public class SyncWorker extends Worker {
    public SyncWorker(@NonNull Context c, @NonNull WorkerParameters p) { super(c, p); }

    @NonNull
    @Override
    public Result doWork() {
        Context c = getApplicationContext();
        try {
            DjuSync.refresh(c);
            return Result.success();
        } catch (DjuSync.NeedSetup e) {
            Store.put(c, "error", e.getMessage());
            Store.put(c, "needSetup", "1");
            TodayWidget.updateAll(c);
            return Result.success();
        } catch (Exception e) {
            Store.put(c, "error", "새로 고치지 못함 · " + (e.getMessage() == null ? "인터넷 확인" : e.getMessage()));
            TodayWidget.updateAll(c);
            return getRunAttemptCount() < 3 ? Result.retry() : Result.success();
        }
    }
}
