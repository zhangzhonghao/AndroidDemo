# 定位功能技术文档

> 适用平台：Android（高德 SDK v11.1） / iOS（Core Location） / 鸿蒙（Huawei Location Kit）
>
> 项目路径：`/home/zhangzhonghao/Documents/Project/AndroidDemo/`
>
> API Key：`47c170f3e9ffb34a8edb5158a2f3c508`

---

## 一、三端定位能力概览

| 维度 | Android（高德） | iOS（Core Location） | 鸿蒙（Location Kit） |
|------|----------------|---------------------|---------------------|
| 定位Client | `AMapLocationClient` | `CLLocationManager` | `GeoLocationManager` |
| 回调接口 | `AMapLocationListener` | `CLLocationManagerDelegate` | `LocationCallback` |
| 定位启动 | `startLocation()` | `startUpdatingLocation()` | `getCurrentLocation()` |
| 定位停止 | `stopLocation()` | `stopUpdatingLocation()` | —（单次定位自动停止）|
| 结果对象 | `AMapLocation` | `CLLocation` | `Location` |
| 隐私合规 | `updatePrivacyShow/Agree` | `requestWhenInUseAuthorization` | `requestLocationPermission` |
| 坐标系 | gcj-02（国测局） | wgs-84（GPS原始） | gcj-02（与高德一致）|

---

## 二、整体流程（详细步骤）

以下为 Android 端完整调用流程，对应 iOS / 鸿蒙的关键节点在步骤中标注。

```
【阶段一：隐私合规初始化】（仅 Android，需要在 setContentView 之前调用）
【iOS】Info.plist 配置 NSLocationWhenInUseUsageDescription
【鸿蒙】config.json 声明 ohos.permission.LOCATION

步骤 1.  隐私声明 ———————————————— AMapLocationClient.updatePrivacyShow(context, true, true)
步骤 2.  隐私授权确认 ———————————— AMapLocationClient.updatePrivacyAgree(context, true)
          ↑ Android v11 SDK 特有，iOS/鸿蒙无此步骤（隐私在权限申请时一并处理）


【阶段二：定位客户端初始化】

步骤 3.  创建定位Client ——————————— new AMapLocationClient(context)
          【iOS】CLLocationManager *manager = [[CLLocationManager alloc] init]
          【鸿蒙】GeoLocationManager geoManager = new GeoLocationManager(context)

步骤 4.  注册定位回调监听器 ———————— client.setLocationListener(listener)
          【iOS】manager.delegate = self
          【鸿蒙】geoManager.setLocationCallback(callback)


【阶段三：定位参数配置】

步骤 5.  创建配置对象 ———————————— new AMapLocationClientOption()
          【iOS】无需配置对象，直接在 manager 上设置属性
          【鸿蒙】LocationRequest request = new LocationRequest()


【非默认参数标注 ★】

步骤 6.  设置定位模式 ———————————— setLocationMode(Hight_Accuracy)   ★ 非默认
          【iOS】manager.desiredAccuracy = kCLLocationAccuracyBest
          【鸿蒙】request.setPriority(PRIORITY_HIGH_ACCURACY)

步骤 7.  设置单次定位 ———————————— setOnceLocation(true)   ★ 非默认（默认false持续定位）
          【iOS】单次定位用 requestLocation()，持续定位用 startUpdatingLocation()
          【鸿蒙】单次定位：getCurrentLocation()，无需此配置

步骤 8.  设置等待最新结果 ————————— setOnceLocationLatest(true)   ★ 非默认
          【iOS】对应 desiredAccuracy 为 Best 时自然等待最新 GPS 数据
          【鸿蒙】无此独立配置

步骤 9.  设置返回地址信息 ————————— setNeedAddress(true)   ★ 非默认（默认true，可选关闭）
          【iOS】用 CLGeocoder 的 reverseGeocodeLocation 单独做逆地理编码
          【鸿蒙】GeoConvert.geocodeAddress() 单独做逆地理编码

步骤 10. 绑定配置到Client —————————— client.setLocationOption(option)
          【iOS】无此步骤（配置直接设在 manager 上）
          【鸿蒙】geoManager.setLocationRequest(request)


【阶段四：运行时权限检查】

步骤 11. 检查定位权限 ————————————— checkSelfPermission(ACCESS_FINE_LOCATION)
          【iOS】CLLocationManager.authorizationStatus()
          【鸿蒙】abilityAccessCtrl.checkPermission(context, LOCATION)

步骤 12. 申请定位权限 ————————————— requestPermissions()   （系统弹窗）
          【iOS】[manager requestWhenInUseAuthorization]
          【鸿蒙】requestPermissionsFromUser(LOCATION, REQ_CODE)


【阶段五：启动定位】

步骤 13. 启动定位 ———————————————— client.startLocation()
          【iOS】持续：[manager startUpdatingLocation]  单次：[manager requestLocation]
          【鸿蒙】geoManager.getCurrentLocation(PRIORITY, callback)


【阶段六：接收定位结果】 （异步回调，结果在主线程）

步骤 14. onLocationChanged(location) ———— 回调触发
          【iOS】locationManager(_:didUpdateLocations:) 回调
          【鸿蒙】onLocationReport(location) 回调

步骤 15. 检查 errorCode / error ————————— errorCode == 0 表示成功
          【iOS】error != nil 表示失败
          【鸿蒙】errcode == 0 表示成功

步骤 16. 提取位置数据 ————————————— 从 AMapLocation 取经纬度、地址等字段
          【iOS】location.coordinate.latitude/longitude
          【鸿蒙】location.latitude/longitude


【阶段七：定位控制与资源释放】

步骤 17. 停止定位 ———————————————— client.stopLocation()
          【iOS】[manager stopUpdatingLocation]
          【鸿蒙】无（单次定位自动停止）

步骤 18. 销毁Client ———————————————— client.onDestroy()
          【iOS】manager = nil（ARC 自动释放）
          【鸿蒙】无显式销毁接口
```

---

## 三、隐私合规（三端对比）

### 3.1 Android 特有 — v11 SDK 隐私初始化

**必须在 `setContentView()` 之前调用，且 `updatePrivacyAgree()` 必须在创建 `AMapLocationClient` 之前调用。**

---

**`AMapLocationClient.updatePrivacyShow(Context, boolean, boolean)`**  ★ 必选

向用户声明高德隐私政策（SDK 内部弹窗或自己展示）。

| 参数 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `context` | `Context` | `this` | Activity 上下文 |
| `isContains` | `boolean` | **`true`** | 高德 SDK 是否使用位置服务 |
| `isShow` | `boolean` | **`true`** | 高德 SDK 是否自行展示隐私弹窗 |

---

**`AMapLocationClient.updatePrivacyAgree(Context, boolean)`**  ★ 必选

用户对隐私政策的最终授权确认。

| 参数 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `context` | `Context` | `this` | Activity 上下文 |
| `isAgree` | `boolean` | **`true`** | 用户是否同意隐私政策 |

> **注意**：若隐私合规未完成就调用定位 API，会触发错误码 `12`（隐私合规未同意）或 `14`（用户未同意隐私政策）。

---

### 3.2 iOS — Info.plist 配置

```xml
<!-- 必须配置，否则 App 在 App Store 审核会被拒 -->
<key>NSLocationWhenInUseUsageDescription</key>
<string>需要您的位置信息以提供定位服务</string>

<!-- 若需要后台定位则追加 -->
<key>NSLocationAlwaysAndWhenInUseUsageDescription</key>
<string>需要在后台持续获取您的位置</string>
```

申请权限：
```objc
// Swift
CLLocationManager().requestWhenInUseAuthorization()
// 若需要后台：requestAlwaysAuthorization()
```

---

### 3.3 鸿蒙 — config.json 权限声明

```json
"requestPermissions": [
  {
    "name": "ohos.permission.LOCATION",
    "reason": "$string:location_reason",
    "usedScene": {
      "abilities": ["EntryAbility"],
      "when": "inuse"
    }
  }
]
```

申请权限：
```typescript
// 动态申请
import abilityAccessCtrl from '@ohos.abilityAccessCtrl';
let atManager = abilityAccessCtrl.createAtManager();
atManager.requestPermissionsFromUser(context, ['ohos.permission.LOCATION'], 1001);
```

---

## 四、定位客户端初始化

### 4.1 Android

---

**`new AMapLocationClient(Context)`**  ★ 构造可能抛 Exception，需 try-catch

创建定位客户端实例。v11 版本构造时若隐私合规未完成会抛异常。

| 参数 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `context` | `Context` | `getApplicationContext()` | **必须用 Application 级别上下文**，避免 Activity 销毁后 Client 失效 |

```java
try {
    locationClient = new AMapLocationClient(getApplicationContext());
} catch (Exception e) {
    // 隐私合规未完成或 API Key 无效
}
```

---

**`AMapLocationClient.setLocationListener(AMapLocationListener)`**

注册定位结果监听器。

| 参数 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `listener` | `AMapLocationListener` | `this` | 实现 `onLocationChanged(AMapLocation)` 回调 |

---

### 4.2 iOS

```objc
// Objective-C
self.locationManager = [[CLLocationManager alloc] init];
self.locationManager.delegate = self;
self.locationManager.desiredAccuracy = kCLLocationAccuracyBest;
self.locationManager.distanceFilter = kCLDistanceFilterNone;
```

| 属性 | 默认值 | 本项目传值 | 说明 |
|------|--------|-----------|------|
| `desiredAccuracy` | `kCLLocationAccuracyBest` | `kCLLocationAccuracyBest` | 定位精度 |
| `distanceFilter` | 非零 | `kCLDistanceFilterNone`（不设过滤）★ 非默认 | 移动多少米触发更新 |

---

### 4.3 鸿蒙

```typescript
// Stage 模型
import geoLocationManager from '@ohos.geoLocationManager';

let geoManager = geoLocationManager.createGeoLocationManager(context);
let locationRequest: geoLocationManager.LocationRequest = {
    priority: geoLocationManager.PRIORITY_HIGH_ACCURACY,
    scenario: geoLocationManager.SCENARIO_NAVIGATION,
    maxAccuracy: 0  // 精度阈值，0表示不限制
};
```

---

## 五、定位参数配置

### 5.1 Android — `AMapLocationClientOption`

> 下述参数本项目均通过 `client.setLocationOption(option)` 绑定到 Client。

---

**`new AMapLocationClientOption()`**

无参构造，创建默认配置对象。

---

**`AMapLocationClientOption.setLocationMode(AMapLocationMode)`**  ★ 非默认

设置定位模式（精度 vs 耗电）。

| 参数值 | 说明 | 精度 | 耗电 |
|--------|------|------|------|
| `Hight_Accuracy` ★本项目用 | 高精度模式 | 1~5m（GPS+网络混合）| 高 |
| `Battery_Saving` | 省电模式 | 100m~（仅网络） | 低 |
| `Device_Sensors` | 传感器模式 | 5~10m（仅设备陀螺仪，加速度计）| 中 |

> ⚠️ 注意：`Hight_Accuracy` 是 SDK 自身拼写（"Hight" 而非 "High"），必须按原样传入。

---

**`AMapLocationClientOption.setOnceLocation(boolean)`**  ★ 非默认（默认 false）

设置是否为单次定位。`true` = 拿到一次结果后自动停止，无需手动调用 `stopLocation()`。

| 参数 | 类型 | 本项目传值 | 默认值 | 说明 |
|------|------|-----------|--------|------|
| `isOnceLocation` | `boolean` | **`true`** | `false` | 单次定位 |

---

**`AMapLocationClientOption.setOnceLocationLatest(boolean)`**  ★ 非默认（默认 false）

是否等待卫星定位结果落地再回调。开启后 SDK 会等待 GPS 首次定位成功再返回，适合对精度要求高的场景。

| 参数 | 类型 | 本项目传值 | 默认值 | 说明 |
|------|------|-----------|--------|------|
| `isOnceLocationLatest` | `boolean` | **`true`** | `false` | 等待 GPS 定位成功后回调 |

---

**`AMapLocationClientOption.setNeedAddress(boolean)`**  ★ 本项目默认 true（可不显式设）

是否返回地址信息（逆地理编码：省市区街道）。

| 参数 | 类型 | 本项目传值 | 默认值 | 说明 |
|------|------|-----------|--------|------|
| `isNeedAddress` | `boolean` | `true` | `true` | 返回地址字段 |

关闭可略微提升响应速度（减少一次网络逆地理请求）。

---

**`AMapLocationClientOption.setHttpTimeOut(int)`**  （本项目未显式设置，使用默认值 30000ms）

定位请求超时时间。

| 参数 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `httpTimeOut` | `int`（毫秒） | `30000` | 超时后触发 errorCode=5（定位超时） |

---

**`AMapLocationClient.setLocationOption(AMapLocationClientOption)`**

将配置对象绑定到 Client。**必须在 `startLocation()` 之前调用**。

| 参数 | 类型 | 说明 |
|------|------|------|
| `option` | `AMapLocationClientOption` | 配置好的参数对象 |

---

### 5.2 iOS — CLLocationManager 属性

| 属性 | 默认值 | 本项目传值 | 说明 |
|------|--------|-----------|------|
| `desiredAccuracy` | `kCLLocationAccuracyBest` | `kCLLocationAccuracyBest` | 同 Android Hight_Accuracy |
| `distanceFilter` | 不为零 | `kCLDistanceFilterNone` ★ 非默认 | 不设移动阈值，每次更新都回调 |
| `activityType` | `CLActivityTypeOther` | `CLActivityTypeOther` | 定位时系统节能策略 |
| `pausesLocationUpdatesAutomatically` | `YES` | `YES` | 系统是否可自动暂停 |

---

### 5.3 鸿蒙 — LocationRequest

| 属性 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `priority` | `LocationPriority` | `PRIORITY_HIGH_ACCURACY` ★ | 同 Android Hight_Accuracy |
| `scenario` | `LocationScenario` | `SCENARIO_NAVIGATION` | 场景：导航/出行/生活 |
| `maxAccuracy` | `number` | `0`（不限制）★ 非默认 | 精度阈值（米），0表示不限制 |
| `timeInterval` | `number` | 实时定位间隔 | 仅持续定位时有效 |
| `distanceInterval` | `number` | 0 | 移动距离阈值（米） |

---

## 六、权限检查与申请

### 6.1 Android 运行时权限

---

**`ContextCompat.checkSelfPermission(Context, String)`**

检查权限是否已授予。

| 参数 | 类型 | 说明 |
|------|------|------|
| `context` | `Context` | Activity 上下文 |
| `permission` | `String` | `Manifest.permission.ACCESS_FINE_LOCATION` |

返回：`PackageManager.PERMISSION_GRANTED`（已授权）或 `PERMISSION_DENIED`（未授权）

---

**`ActivityCompat.requestPermissions(Activity, String[], int)`**

弹出系统权限申请对话框。

| 参数 | 类型 | 本项目传值 | 说明 |
|------|------|-----------|------|
| `activity` | `Activity` | `this` | 当前 Activity |
| `permissions` | `String[]` | `ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION` | 同时申请精确定位+粗略定位 |
| `requestCode` | `int` | `1001` | 用于在回调中区分来源 |

---

**`Activity.onRequestPermissionsResult(int, String[], int[])`**

权限申请结果回调。

| 参数 | 说明 |
|------|------|
| `requestCode` | 区分是哪次申请（本项目用 `1001`） |
| `grantResults` | 授权结果数组，`0`=授权，`-1`=拒绝 |

---

### 6.2 AndroidManifest.xml 权限声明（静态配置）

```xml
<!-- 精确定位：GPS -->
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />

<!-- 粗略定位：网络基站/WiFi -->
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />

<!-- 高德 SDK API Key（必须声明，否则 errorCode=13） -->
<meta-data
    android:name="com.amap.api.v2.apikey"
    android:value="47c170f3e9ffb34a8edb5158a2f3c508" />
```

---

### 6.3 iOS 权限申请

| 权限 | Info.plist Key | 说明 |
|------|---------------|------|
| 使用时定位 | `NSLocationWhenInUseUsageDescription` | 必填，审核必需 |
| 始终定位 | `NSLocationAlwaysAndWhenInUseUsageDescription` | 后台定位必需 |

```objc
CLAuthorizationStatus status = [CLLocationManager authorizationStatus];
if (status == kCLAuthorizationStatusNotDetermined) {
    [self.locationManager requestWhenInUseAuthorization];
}
```

---

## 七、定位控制

### 7.1 Android

---

**`AMapLocationClient.startLocation()`**

启动定位。**无参数**，启动行为由 `AMapLocationClientOption` 配置决定。

> `setOnceLocation(true)` 时：自动在首次定位成功后停止。<br>
> `setOnceLocation(false)` 时：持续定位，需手动调用 `stopLocation()` 停止。

---

**`AMapLocationClient.stopLocation()`**

停止定位。建议在 `onPause()` 或 `onDestroy()` 中调用以节省电量。

---

**`AMapLocationClient.onDestroy()`**

销毁定位 Client，释放资源。**必须在 Activity 的 `onDestroy()` 中调用**。

```java
@Override
protected void onDestroy() {
    super.onDestroy();
    if (locationClient != null) {
        locationClient.stopLocation();
        locationClient.onDestroy();
        locationClient = null;
    }
}
```

---

### 7.2 iOS

```objc
// 启动定位
[self.locationManager startUpdatingLocation];

// 单次定位（不需要停止，iOS 自动在获取到结果后停止）
[self.locationManager requestLocation];

// 停止定位
[self.locationManager stopUpdatingLocation];
```

---

### 7.3 鸿蒙

```typescript
// 单次定位（自动停止，无需手动停止）
geoLocationManager.getCurrentLocation(geoLocationManager.PRIORITY_HIGH_ACCURACY, (err, location) => {
    if (err) {
        console.error('定位失败: ' + err.message);
        return;
    }
    console.info('纬度: ' + location.latitude + ', 经度: ' + location.longitude);
});

// 持续定位
geoLocationManager.on('locationChange', {
    priority: geoLocationManager.PRIORITY_HIGH_ACCURACY,
    scenario: geoLocationManager.SCENARIO_NAVIGATION
}, (location) => {
    console.info('纬度: ' + location.latitude + ', 经度: ' + location.longitude);
});

// 停止持续定位
geoLocationManager.off('locationChange');
```

---

## 八、定位结果回调

### 8.1 Android

---

**`AMapLocationListener.onLocationChanged(AMapLocation)`**

定位结果回调接口，在**主线程**执行。

| 参数 | 类型 | 说明 |
|------|------|------|
| `aMapLocation` | `AMapLocation` | 定位结果对象，`null` 表示定位失败（非错误码，SDK 内部异常） |

---

### 8.2 iOS

```objc
// Objective-C delegate
- (void)locationManager:(CLLocationManager *)manager
    didUpdateLocations:(NSArray<CLLocation *> *)locations {
    CLLocation *location = locations.lastObject;
    double latitude = location.coordinate.latitude;
    double longitude = location.coordinate.longitude;
    double accuracy = location.horizontalAccuracy; // 精度（米）
}

- (void)locationManager:(CLLocationManager *)manager didFailWithError:(NSError *)error {
    NSLog(@"定位失败: %@", error.localizedDescription);
}
```

```swift
// Swift
func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
    guard let location = locations.last else { return }
    print("纬度: \(location.coordinate.latitude), 经度: \(location.coordinate.longitude)")
}
```

---

### 8.3 鸿蒙

```typescript
let callback: LocationCallback = {
    onLocationReport(location: geoLocationManager.Location) {
        console.info('纬度: ' + location.latitude + ', 经度: ' + location.longitude);
        console.info('精度: ' + location.accuracy + ' 米');
        console.info('地址: ' + location.administrativeArea + location.city + location.district);
    },
    onError(errcode: number, errMsg: string) {
        console.error('定位失败: ' + errMsg);
    }
};

geoLocationManager.on('locationChange', callback);
```

---

## 九、定位结果字段映射

### 9.1 Android — `AMapLocation` getter 方法

| Android 方法 | 返回值 | 说明 |
|-------------|--------|------|
| `getLatitude()` | `double` | 纬度（gcj-02） |
| `getLongitude()` | `double` | 经度（gcj-02） |
| `getAccuracy()` | `float` | 精度（米） |
| `getCountry()` | `String` | 国家 |
| `getProvince()` | `String` | 省份/直辖市 |
| `getCity()` | `String` | 城市 |
| `getDistrict()` | `String` | 区/县 |
| `getRoad()` | `String` | 街道 |
| `getStreet()` | `String` | 门牌号 |
| `getAoiName()` | `String` | AOI（商场/建筑名称） |
| `getAddress()` | `String` | 完整地址文字 |
| `getLocationDetail()` | `String` | 补充信息（基站/WiFi ID） |
| `getErrorCode()` | `int` | 错误码，0=成功 |
| `getErrorInfo()` | `String` | 错误描述 |
| `getLocationType()` | `int` | 定位类型 |
| `getGpsAccuracyStatus()` | `int` | GPS 精度状态 |
| `getCoordinateType()` | `String` | 坐标系类型，默认 `gcj02` |

---

### 9.2 iOS — `CLLocation` 属性

| iOS 属性 | 返回值 | 对应 Android 字段 |
|---------|--------|------------------|
| `coordinate.latitude` | `CLLocationDegrees` | `getLatitude()` |
| `coordinate.longitude` | `CLLocationDegrees` | `getLongitude()` |
| `horizontalAccuracy` | `CLLocationAccuracy`（米） | `getAccuracy()` |
| `verticalAccuracy` | `CLLocationAccuracy`（米） | 无直接对应 |
| `altitude` | `CLLocationDistance` | 无直接对应 |
| `timestamp` | `NSDate` | 无直接对应 |
| `speed` | `CLLocationSpeed`（m/s） | 无直接对应 |
| `course` | `CLLocationDirection`（度数） | 无直接对应 |

> iOS 的逆地理编码需要单独调用 `CLGeocoder.reverseGeocodeLocation()` 获取地址字段（对应 Android `getAddress()`）。

---

### 9.3 鸿蒙 — `Location` 属性

| 鸿蒙属性 | 类型 | 对应 Android 字段 |
|---------|------|------------------|
| `latitude` | `number` | `getLatitude()` |
| `longitude` | `number` | `getLongitude()` |
| `accuracy` | `number`（米） | `getAccuracy()` |
| `altitude` | `number` | 无直接对应 |
| `speed` | `number`（m/s） | 无直接对应 |
| `time` | `number`（时间戳） | 无直接对应 |
| `direction` | `number`（度数） | 无直接对应 |

> 鸿蒙获取地址需要调用 `GeoConvert.geocodeAddress()` 单独做逆地理编码。

---

## 十、定位类型常量（Android）

| 常量 | 值 | 说明 | 对应 iOS |
|------|---|------|---------|
| `LOCATION_TYPE_GPS` | 1 | GPS 定位 | `kCLLocationAccuracyBest`+GPS |
| `LOCATION_TYPE_WIFI` | 2 | WiFi 定位 | 通过 WiFi 路由 |
| `LOCATION_TYPE_CELL` | 3 | 基站定位 | 通过蜂窝基站 |
| `LOCATION_TYPE_AMAP` | 4 | 高德融合定位（推荐） | GPS+网络融合 |
| `LOCATION_TYPE_NETWORK` | 5 | 网络定位 | IP/基站/WiFi 混合 |
| `LOCATION_TYPE_OFFLINE` | 6 | 离线定位 | 无网络时缓存定位 |
| `LOCATION_TYPE_FAST` | 8 | 快速定位 | 系统缓存 |
| `LOCATION_TYPE_COARSE_LOCATION` | 19 | 粗略定位 | `kCLLocationAccuracyThreeKilometers` |

---

## 十一、错误码与错误处理

### 11.1 Android 错误码

| 错误码 | 说明 | 排查建议 |
|--------|------|---------|
| `0` | 定位成功 | — |
| `1` | 位置未知 | 换个环境重试 |
| `2` | 定位权限被拒绝 | 检查权限是否授予 |
| `3` | 网络异常 | 检查网络连接 |
| `4` | GPS 异常 | 检查设备 GPS 是否开启 |
| `5` | 定位超时 | 信号弱，可尝试省电模式 |
| `6` | 服务不存在 | 重装 App |
| `7` | 服务连接失败 | 网络问题 |
| `9` | 定位结果错误 | 切换飞行模式重试 |
| `12` | 隐私合规未同意 | v11 特有，确认 `updatePrivacyAgree(true)` 已调用 |
| `13` | API Key 校验失败 | 检查 `AndroidManifest.xml` 中 `com.amap.api.v2.apikey` |
| `14` | 用户未同意隐私政策 | v11 特有，确认 `updatePrivacyAgree(true)` 已调用 |

---

### 11.2 iOS 错误码（NSError）

| error.code | 说明 | 对应 Android |
|-----------|------|-------------|
| `kCLErrorLocationUnknown` | 位置未知 | 1 |
| `kCLErrorDenied` | 权限被拒绝 | 2 |
| `kCLErrorNetwork` | 网络错误 | 3 |
| `kCLErrorHeadingFailure` | GPS 失败 | 4 |
| `kCLErrorGeocodeFoundNoResult` | 地理编码无结果 | — |
| `kCLErrorGeocodeFoundPartialResult` | 部分结果 | — |
| `kCLErrorGeocodeCanceled` | 取消 | — |
| `kCLErrorLocationDiscontinued` | 定位中断 | — |

---

### 11.3 鸿蒙错误码

| errcode | 说明 | 对应 Android |
|---------|------|-------------|
| `0` | 成功 | 0 |
| `102` | 权限不足 | 2 |
| `108` | 网络不可用 | 3 |
| `101` | 服务不可用 | 6/7 |
| `103` | 参数错误 | — |

---

## 十二、非默认参数速查表

> 以下为本项目代码中**显式设置且与默认值不同**的参数，方便跨端开发对照。

| 参数 | 方法 | 默认值 | 本项目值 | 说明 |
|------|------|--------|---------|------|
| `isOnceLocation` | `setOnceLocation(boolean)` | `false` | **`true`** | 单次定位，获取一次后自动停止 |
| `isOnceLocationLatest` | `setOnceLocationLatest(boolean)` | `false` | **`true`** | 等待 GPS 首次定位成功后再回调 |
| `locationMode` | `setLocationMode(AMapLocationMode)` | `Battery_Saving` | **`Hight_Accuracy`** | 高精度 GPS+网络混合 |
| `isNeedAddress` | `setNeedAddress(boolean)` | `true` | `true`（显式设） | 返回地址信息（逆地理） |
| `context` | `new AMapLocationClient(Context)` | — | `getApplicationContext()` | **必须用 Application 级别上下文** |

---

## 十三、坐标系说明

| 平台 | 默认坐标系 | 说明 |
|------|-----------|------|
| Android（高德 SDK） | **gcj-02** | 国测局坐标系，与中国地图厂商一致 |
| iOS（Core Location） | **wgs-84** | GPS 原始坐标系（地球坐标系） |
| 鸿蒙（Location Kit） | **gcj-02** | 与高德一致，与中国地图一致 |

> 若 iOS 需要在中国地图上展示，需将 wgs-84 转换为 gcj-02。高德 SDK 提供 `CoordinateConverter` 工具类做此转换。

---

## 十四、生命周期管理

### 14.1 Android

```
onCreate()                  → 初始化隐私合规 + 创建 Client + 设置参数
onResume()                  → 可选：若需要前台持续定位可在此 startLocation()
onPause()                   → 停止持续定位（节省电量）
onDestroy()                 → stopLocation() + client.onDestroy() + 置 null
```

> **注意**：`onDestroy()` 中的 `client.onDestroy()` 即使 `locationClient` 已为 null 也应确保执行过 `stopLocation()`，避免后台持续耗电。

---

### 14.2 iOS

```
viewDidAppear()             → startUpdatingLocation() 或 requestLocation()
viewWillDisappear()         → stopUpdatingLocation()
dealloc / deinit            → manager = nil（ARC 自动释放）
```

---

### 14.3 鸿蒙

```
onPageShow()                → getCurrentLocation() 或 on('locationChange')
onPageHide()                → off('locationChange')
```

---

## 十五、构建配置速查

| 项目 | 值 |
|------|-----|
| compileSdk / targetSdk | 34 |
| AGP | 8.4.2 |
| Gradle | 8.7 |
| 定位 SDK | `AMap_Location_V11.1.001_20260402.jar`（官方 JAR）|
| debug keystore | `app/debug.keystore`（alias: `androiddebugkey`，密码: `android`）|
| keystore SHA1 | `C2:17:4F:88:DE:A0:9A:93:50:93:18:07:24:35:8C:9C:84:66:75:A5` |

---

## 十六、待实现功能

| Activity | 功能 | 状态 |
|----------|------|------|
| `LocationGeofenceActivity` | 电子围栏 | 空桩 |
| `LocationDistanceActivity` | 距离判断 | 空桩 |
| `LocationMapActivity` | 静态地图 | 空桩 |
| `LocationNavigationActivity` | 导航 | 空桩 |
