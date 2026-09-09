# 文档扫描 - BDD 用例

## 基本信息

| 字段 | 内容 |
|------|------|
| 功能名称 | 文档扫描 |
| 功能包名 | `com.example.androiddemo.tools.DocumentScannerActivity`（主页）、`DocumentCameraActivity`（拍照页） |
| 所属分组 | 工具 (Tools) |
| 入口位置 | AndroidDemo → 工具分组 → 文档扫描 |
| 技术依赖 | CameraX (全屏实时预览)、OpenCV 4.x (边缘检测+透视矫正)、系统相册 |
| 参考项目 | [mayuce/AndroidDocumentScanner](https://github.com/mayuce/AndroidDocumentScanner)（复用 OpenCV 边缘检测 + 透视矫正核心算法） |
| 输出规格 | 300 DPI，JPEG 压缩至 2-3MB |

## 页面结构（三页面）

### 主页（DocumentScannerActivity）

```
┌──────────────────────────────────────┐
│  标题栏: "文档扫描"                     │  ← Toolbar，返回箭头
├──────────────────────────────────────┤
│                                      │
│                                      │
│           📄 文档扫描                  │  ← 居中大图标
│                                      │
│    将文档对准相机，自动识别边缘          │  ← 说明文字
│                                      │
│                                      │
│        [📷 拍照扫描]                    │  ← 主按钮，跳转拍照页
│        [🖼 从相册选择]                  │  ← 次按钮，打开系统相册
│                                      │
│                                      │
└──────────────────────────────────────┘
```

### 拍照页（DocumentCameraActivity）— 全屏竖屏

```
┌──────────────────────────────────────┐
│                                      │
│                                      │
│          CameraX 实时预览              │
│          (全屏，竖屏)                   │
│                                      │
│            ┌──────────────┐          │  ← 蓝色检测框（竖屏比例，≈A4）
│            │              │          │     自动贴合文档四角边缘
│            │   (文档内容)   │          │     竖屏方向，可视范围最大化
│            │              │          │     框内区域即为裁剪结果
│            │              │          │
│            └──────────────┘          │
│                                      │
│                                      │
├──────────────────────────────────────┤
│                  [◎ 拍摄]             │  ← 底部居中圆形快门按钮
└──────────────────────────────────────┘
```

### 结果页（DocumentScannerActivity 内 Fragment/ViewStub 切换）

```
┌──────────────────────────────────────┐
│  标题栏: "扫描结果"        [✓ 完成]     │
├──────────────────────────────────────┤
│                                      │
│  ┌────────────────────────────────┐  │
│  │                                │  │
│  │    (裁剪+滤镜后的文档图片)       │  │  ← ImageView，可缩放
│  │                                │  │
│  └────────────────────────────────┘  │
│                                      │
│  滤镜: [原图] [增强] [黑白] [灰度] [水印] │  ← 水平滚动选择器
│                                      │
├──────────────────────────────────────┤
│  [💾 保存图片]  [📄 保存PDF]  [📤 分享] │  ← 底部操作栏
└──────────────────────────────────────┘
```

## 滤镜效果说明

| 滤镜 | 效果 | 算法 |
|------|------|------|
| 原图 | 无处理，直出裁剪结果 | — |
| **增强**（默认） | 提升对比度+锐化，文字更清晰 | 自适应直方图均衡化 + Unsharp Mask |
| 黑白 | 纯黑白二值化，类扫描仪效果 | 自适应阈值二值化（OTSU） |
| 灰度 | 去色保留灰度层次 | 加权灰度转换 |
| 水印 | 在增强滤镜基础上，右下角叠加水印文字 | 增强滤镜 + Canvas.drawText("zzh")，半透明白色，14sp |

## DPI 与压缩规格

| 参数 | 值 | 说明 |
|------|----|------|
| 目标 DPI | 300 | 打印级清晰度 |
| 参考尺寸 | A4 = 8.27"×11.69" | 输出位图像素 = A4尺寸 × 300 DPI ≈ 2480×3508 px |
| 实际尺寸 | 按检测到的文档比例缩放 | 短边 ≥ 2480px，长边等比缩放 |
| 目标文件大小 | 2-3 MB | JPEG 压缩质量动态调整 |
| 压缩策略 | 二分法试凑 quality 值 | 从 quality=95 开始，逐步降低直到文件大小 ≤ 3MB，确保 ≥ 2MB 则停止 |

## 状态流转

```
[主页] ──拍照──→ [全屏拍照页] ──拍摄──→ 自动裁剪(300DPI)
                                           │
[主页] ──选图──→ 自动裁剪(300DPI) ←─────────┘
                       │
                       ▼
              [结果页: 滤镜选择]
                       │
       ┌───────────────┼───────────────┐
       ▼               ▼               ▼
  保存图片(JPEG)   保存PDF(A4)   系统分享(图片/PDF)
  (300DPI,2-3MB)
```

## 场景列表

共 11 个场景：3 个核心流程 + 3 个滤镜交互 + 2 个保存分享 + 3 个异常处理。

---

### 场景 1：全屏拍照并实时检测自动裁剪

```gherkin
Scenario: 全屏拍照时实时检测文档边缘并自动裁剪
  Given 用户在主页点击「拍照扫描」按钮
  And 相机权限已被授予
  When 进入全屏拍照页面
  Then CameraX 全屏竖屏预览启动
  And 画面中央出现蓝色检测框叠加层
  And 检测框为竖屏比例，近似 A4 纸张形状
  When 用户将相机对准一份文档
  Then 蓝色检测框自动贴合文档四角边缘
  When 用户移动相机调整角度
  Then 检测框实时跟随文档边缘重新定位
  When 用户点击底部「拍摄」按钮
  Then 当前帧被捕获
  And 系统使用检测框四角坐标执行透视矫正裁剪
  And 裁剪结果输出为 300 DPI 的高清图片
  And 返回主页并切换到结果页
  And 裁剪后的文档图片以「增强」滤镜显示
  And 最终保存的 JPEG 文件大小在 2-3MB 范围内
```

**要点：**
- CameraX 配置：Preview（全屏竖屏） + ImageCapture + ImageAnalysis
- ImageAnalysis 降采样到 600px 宽 → OpenCV `NativeClass.getPoint()` 实时检测
- 检测框：自定义 `OverlayView` 在 PreviewView 上层绘制蓝色矩形（strokeWidth=3dp）
- 每 200ms 更新检测框位置
- 检测失败不显示框，拍摄时使用全图
- 拍摄后透视矫正 → 按 300 DPI 缩放 → JPEG 压缩至 2-3MB

---

### 场景 2：从相册选择并自动裁剪

```gherkin
Scenario: 从相册选择文档图片并自动裁剪
  Given 用户在主页
  When 用户点击「从相册选择」按钮
  Then 系统相册被打开
  When 用户选择一张包含文档的图片
  Then 返回主页并进入结果页
  And OpenCV 自动检测文档四角边缘
  And 自动执行透视矫正裁剪并输出 300 DPI
  And 裁剪后图片以「增强」滤镜显示
  And JPEG 文件大小在 2-3MB 范围内
```

**要点：**
- `Intent.ACTION_PICK`
- 选图后自动旋转矫正（旋转 90°×4，取首次检测到有效边缘的方向）
- 检测失败使用全图
- 同样遵循 300 DPI + 2-3MB 压缩规则

---

### 场景 3：切换颜色滤镜

```gherkin
Scenario: 切换颜色滤镜查看效果
  Given 用户在结果页
  And 当前显示「增强」滤镜
  When 用户点击「黑白」滤镜按钮
  Then 图片切换为黑白二值化效果
  And 「黑白」高亮选中
  When 用户点击「灰度」滤镜按钮
  Then 图片切换为灰度效果
  When 用户点击「原图」滤镜按钮
  Then 图片恢复原始裁剪结果
```

**要点：**
- 滤镜选择器：水平 `RecyclerView`，每项圆形图标+文字标签
- 保留原始 300 DPI `originalBitmap`，滤镜在副本上操作
- 默认选中「增强」

---

### 场景 4：添加水印

```gherkin
Scenario: 为文档添加水印
  Given 用户在结果页
  When 用户点击「水印」滤镜按钮
  Then 图片在「增强」滤镜基础上，右下角叠加水印文字「zzh」
  And 水印为半透明白色，字号适中不遮挡正文
  And 「水印」按钮高亮选中
  When 用户切换到其他滤镜再切回「水印」
  Then 水印仍然叠加在当前选择的滤镜效果之上
```

**要点：**
- 水印基于**当前选中滤镜**叠加上去，非固定叠加在增强上
- 实现：在滤镜处理后的 Bitmap 上用 `Canvas.drawText()` 绘制
- 文字：`"zzh"`，颜色 `#80FFFFFF`（50%透明白色），字号 40sp（相对 300 DPI 约 160px）
- 位置：右下角，距边缘 48dp 的 padding
- 抗锯齿：`paint.setAntiAlias(true)` + `paint.setSubpixelText(true)`

---

### 场景 5：300 DPI 输出与 2-3MB 压缩

```gherkin
Scenario: 保存结果时自动满足 300 DPI 和 2-3MB 文件大小
  Given 用户在结果页
  And 已选择滤镜效果
  When 用户点击「保存图片」
  Then 输出图片尺寸按 300 DPI 计算（短边 ≥ 2480px）
  And JPEG 文件大小在 2-3MB 之间
  And 图片保存到系统相册
  And 提示「图片已保存到相册」

  When 用户点击「保存 PDF」
  Then PDF 中嵌入的图片同样满足 300 DPI
  And PDF 文件保存到 Downloads 目录
```

**要点：**
- DPI 计算：`targetPixels = docInchSize × 300`，短边不小于 2480px
- JPEG 压缩二分法：
  ```
  quality_high = 100, quality_low = 50
  while quality_high - quality_low > 1:
      quality = (high + low) / 2
      compress(quality) → fileSize
      if fileSize > 3MB: quality_low = quality
      elif fileSize < 2MB: quality_high = quality  
      else: break
  ```
- PDF 使用 Android `PdfDocument`，页面 A4，图片居中适配

---

### 场景 6：分享扫描结果（图片/PDF）

```gherkin
Scenario: 分享扫描结果
  Given 用户在结果页已选择滤镜
  When 用户点击「分享」按钮
  Then 弹出底部弹窗：分享图片 / 分享 PDF
  When 选择「分享图片」
  Then 当前滤镜结果生成临时 JPEG（300 DPI, 2-3MB）
  And 通过 FileProvider 打开系统分享菜单
  When 选择「分享 PDF」
  Then 当前滤镜结果生成临时 PDF 文件
  And 通过 FileProvider 打开系统分享菜单
```

**要点：**
- 临时文件存 `cacheDir`，`onDestroy` 清理
- 分享规格与保存一致

---

### 场景 7：相机权限被拒绝

```gherkin
Scenario: 相机权限被拒绝
  Given 用户在主页点击「拍照扫描」
  And 相机权限未被授予
  Then 系统弹出权限请求弹窗
  When 用户拒绝授权
  Then 不进入拍照页
  And 主页提示「需要相机权限才能拍照扫描」
  And 「拍照扫描」按钮置灰
  And 「从相册选择」按钮保持可用
```

---

### 场景 8：OpenCV 初始化失败

```gherkin
Scenario: OpenCV 库加载失败时降级
  Given OpenCV native 库无法加载
  When 用户拍照或选图
  Then 跳过边缘检测
  And 使用全图作为裁剪结果
  And 结果页提示「文档检测不可用，已使用原图」
  And 滤镜功能仍可用（在原图上操作）
```

---

### 场景 9：存储空间不足

```gherkin
Scenario: 存储空间不足时保存失败
  Given 用户在结果页
  When 用户点击保存
  And 设备存储空间不足
  Then 保存操作失败
  And 提示「存储空间不足，保存失败」
  And 不产生损坏的残留文件
```

---

### 场景 10：拍照页返回

```gherkin
Scenario: 拍照页按返回键回到主页
  Given 用户在全屏拍照页
  When 用户按返回键
  Then 关闭拍照页
  And 释放 CameraX 资源
  And 回到文档扫描主页
  And 主页状态不变（无残留图片）
```

---

### 场景 11：退出时释放所有资源

```gherkin
Scenario: 退出页面时释放资源
  Given 用户在任何页面
  When 用户按返回退出
  Then CameraX 资源被释放
  And ImageAnalysis 停止
  And cacheDir 临时文件被清理
  And 已保存到相册的文件不受影响
```

---

## 不在此次范围

- 多页连续扫描
- OCR 文字识别
- 手动调整文档四角
- 自定义水印文字（固定 "zzh"）
