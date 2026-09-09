# Android 应用埋点技术文档

> 记录 App 运行日志到本地文件的能力封装，支持自定义埋点、Crash、白屏、卡顿、性能监控。

## 整体流程

```
┌─────────────┐     ┌──────────────┐     ┌─────────────┐
│  MainActivity │ ──▶ │ 埋点Activity  │ ──▶ │  本地文件   │
└─────────────┘     └──────────────┘     └─────────────┘
                           │
        ┌──────────────────┼──────────────────┐
        ▼                  ▼                  ▼
  ┌──────────┐      ┌──────────┐      ┌──────────┐
  │ 自定义埋点 │      │Crash/白屏│      │ 性能埋点  │
  │  文本输入  │      │ /卡顿    │      │ 启动耗时  │
  └──────────┘      └──────────┘      └──────────┘
```

## Android 端实现

### 1. 自定义埋点

**功能**：用户输入文本，点击记录按钮，保存到本地文件。

**布局**：`activity_trace_custom.xml`

```xml
<LinearLayout orientation:vertical>
    <EditText
        android:id="@+id/et_custom_trace"
        android:hint="输入埋点内容" />

    <Button
        android:id="@+id/btn_save_trace"
        android:text="记录" />
</LinearLayout>
```

**核心代码**：`CustomTraceActivity.java`

```java
private void saveCustomTrace(String content) {
    String fileName = "custom_trace_" + timestamp + ".txt";
    File file = new File(getFilesDir(), fileName);

    String log = "=== 自定义埋点 ===\n" +
                 "时间: " + timestamp + "\n" +
                 "内容: " + content;

    FileOutputStream fos = new FileOutputStream(file);
    fos.write(log.getBytes());
    fos.close();
}
```

**文件存储**：`getFilesDir()/custom_trace_YYYYMMDD_HHmmss.txt`

---

### 2. Crash 埋点

**功能**：触发空指针异常，捕获栈信息保存到本地。

**布局**：`activity_trace_crash.xml`

```xml
<LinearLayout orientation:vertical>
    <TextView android:text="点击按钮触发空指针异常" />
    <Button
        android:id="@+id/btn_trigger_crash"
        android:text="触发Crash" />
</LinearLayout>
```

**核心代码**：`CrashTraceActivity.java`

```java
private void saveCrashTrace(String stackTrace) {
    String fileName = "crash_trace_" + timestamp + ".txt";
    File file = new File(getFilesDir(), fileName);

    String log = "=== Crash 埋点 ===\n" +
                 "时间: " + timestamp + "\n" +
                 "异常类型: NullPointerException\n" +
                 "栈信息:\n" + stackTrace;

    FileOutputStream fos = new FileOutputStream(file);
    fos.write(log.getBytes());
    fos.close();
}

// 触发空指针
String nullStr = null;
nullStr.toString(); // NullPointerException
```

**文件存储**：`getFilesDir()/crash_trace_YYYYMMDD_HHmmss.txt`

---

### 3. 白屏埋点

**功能**：模拟白屏 5 秒，捕获异常日志。

**布局**：`activity_trace_white_screen.xml`

```xml
<LinearLayout orientation:vertical>
    <TextView android:text="点击按钮触发白屏5秒" />
    <Button
        android:id="@+id/btn_trigger_white_screen"
        android:text="触发白屏" />
</LinearLayout>
```

**核心代码**：`WhiteScreenTraceActivity.java`

```java
// 使用 View.postDelayed 模拟白屏阻塞
whiteScreenView.postDelayed(() -> {
    // 5秒后仍未完成，判定为白屏
    saveWhiteScreenTrace("白屏异常：页面5秒内未完成渲染");
}, 5000);

// 渲染完成后移除延迟任务
whiteScreenView.removeCallbacks(renderTask);
```

**文件存储**：`getFilesDir()/white_screen_trace_YYYYMMDD_HHmmss.txt`

---

### 4. 卡顿埋点

**功能**：在主线程执行耗时操作，捕获卡顿日志。

**布局**：`activity_trace_lag.xml`

```xml
<LinearLayout orientation:vertical>
    <TextView android:text="点击按钮触发卡顿" />
    <Button
        android:id="@+id/btn_trigger_lag"
        android:text="触发卡顿" />
</LinearLayout>
```

**核心代码**：`LagTraceActivity.java`

```java
// 主线程执行耗时操作
try {
    Thread.sleep(3000); // 模拟3秒卡顿
} catch (InterruptedException e) {
    String stackTrace = Log.getStackTraceString(e);
    saveLagTrace("主线程阻塞", stackTrace);
}
```

**文件存储**：`getFilesDir()/lag_trace_YYYYMMDD_HHmmss.txt`

---

### 5. 性能埋点

**功能**：进入页面时自动记录启动速度，返回时计算总耗时。

**布局**：`activity_trace_performance.xml` + `activity_performance_measure.xml`

```java
// PerformanceTraceActivity.java
@Override
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    // ★ 进入页面立即记录启动时间
    PerformanceTraceActivity.startupTime = System.currentTimeMillis();
    setContentView(R.layout.activity_trace_performance);

    // 点击后启动空白页测量
    btnStartPerformance.setOnClickListener(v -> {
        startActivityForResult(
            new Intent(this, PerformanceMeasureActivity.class),
            REQUEST_PERFORMANCE_TEST
        );
    });
}

@Override
protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == REQUEST_PERFORMANCE_TEST) {
        long measureTime = data.getLongExtra("measureTime", 0);
        long totalDuration = measureTime - startupTime;
        // 保存启动耗时日志
        savePerformanceLog(totalDuration);
    }
}
```

**PerformanceMeasureActivity.java**（空白测量页）

```java
@Override
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_performance_measure);

    long measureTime = System.currentTimeMillis();
    Intent result = new Intent();
    result.putExtra("measureTime", measureTime);
    setResult(RESULT_OK, result);
    finish(); // 立即关闭返回
}
```

**文件存储**：`getFilesDir()/performance_trace_YYYYMMDD_HHmmss.txt`

---

## 参数速查

| 参数 | 说明 | 默认值 |
|------|------|--------|
| 日志存储路径 | `context.getFilesDir()` | /data/data/com.example.androiddemo/files/ |
| 文件名前缀 | 自定义: custom_trace / crash_trace / white_screen_trace / lag_trace / performance_trace | — |
| 时间戳格式 | `yyyyMMdd_HHmmss` | — |

## 注意事项

- **Crash 捕获**：实际生产环境建议使用 `Thread.setDefaultUncaughtExceptionHandler` 全局捕获
- **白屏判定**：本文用 5 秒超时模拟，生产环境可结合 `Choreographer` 帧率检测
- **卡顿检测**：生产环境建议使用 `BlockCanary` 或 `Looper.printer` 监测
- **性能埋点**：生产环境建议使用 `AOP` 或 `字节码插桩` 自动插入打点代码
