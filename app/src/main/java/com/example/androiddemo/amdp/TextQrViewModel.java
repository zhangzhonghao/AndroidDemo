package com.example.androiddemo.amdp;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.zxing.WriterException;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class TextQrViewModel extends ViewModel {
    static final class State {
        final Bitmap bitmap;
        final boolean generating;
        final String error;

        State(Bitmap bitmap, boolean generating, String error) {
            this.bitmap = bitmap;
            this.generating = generating;
            this.error = error;
        }
    }

    private final MutableLiveData<State> state =
            new MutableLiveData<>(new State(null, false, null));
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Future<?> pending;
    private String text = "";
    private int revision;

    LiveData<State> getState() {
        return state;
    }

    String getText() {
        return text;
    }

    void setText(String value) {
        if (text.equals(value)) {
            return;
        }
        text = value;
        cancelPending();
        state.setValue(new State(null, false, null));
    }

    void generate() {
        cancelPending();
        final String snapshot = text;
        try {
            TextQrGenerator.validate(snapshot);
        } catch (IllegalArgumentException error) {
            state.setValue(new State(null, false, error.getMessage()));
            return;
        }
        final int requestRevision = revision;
        state.setValue(new State(null, true, null));
        pending = executor.submit(() -> {
            try {
                Bitmap bitmap = TextQrGenerator.generate(snapshot);
                mainHandler.post(() -> {
                    // 输入变化或页面关闭后，旧任务的结果不能覆盖新内容。
                    if (requestRevision != revision) {
                        bitmap.recycle();
                        return;
                    }
                    state.setValue(new State(bitmap, false, null));
                });
            } catch (WriterException | IllegalArgumentException error) {
                mainHandler.post(() -> {
                    if (requestRevision == revision) {
                        state.setValue(new State(null, false, "生成失败，请调整文本后重试"));
                    }
                });
            }
        });
    }

    private void cancelPending() {
        revision++;
        if (pending != null) {
            pending.cancel(true);
            pending = null;
        }
    }

    @Override
    protected void onCleared() {
        cancelPending();
        executor.shutdownNow();
        // 已显示的 Bitmap 交由 GC 回收，避免渲染线程仍使用时提前 recycle。
    }
}
