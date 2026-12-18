# AdSkipRef —— 小游戏/小程序广告跳过 参考实现

一个**只用于学习**的 Xposed 模块骨架：把前面对 Dyvv、FuckMiniappAD 的分析结论落成可读、可编译、可迭代的工程。约 1070 行 Java，9 个类，没有加密、没有 native、没有混淆。

> ⚠️ 仅供技术学习：修改客户端行为、伪造广告完播信号违反抖音用户协议，服务端对账可识别，账号有风控风险。不要分发、不要商用。

---


## 零、手机上直接出包（不需要电脑）

见 `手机GitHub出包手册.md`：手机浏览器建一个仓库 → 粘贴 `.github/workflows/build.yml` → 上传 `AdSkipRef.zip` → Actions 自动出 apk → 页面底部 Artifacts 下载。

工程已内置 `xposed-stub` 桩模块（`compileOnly project(':xposed-stub')`），**不需要 api-82.jar，也不需要访问 api.xposed.info**，云端构建只依赖 google() 和 mavenCentral()。


## 零·二、默认只观测，不伪造

`ad/AdSpy.java` 是纯观测模块（只读：不 emit、不 setResult、不改宿主任何状态），默认就在跑；
`ad/StateForger.java` 里的伪造由 `ENABLE_FORGE = false` 控制，默认**关闭**。

也就是说：装上去之后的行为和没装完全一样，只多了几行日志 —— 日志里能看清广告 SDK 到底发了
哪些事件、每个 payload 长什么样。要打开伪造，只改一个常量：

```java
private static final boolean ENABLE_FORGE = false;   // 改成 true
```

41.6.0 实测事件序列（`loaded {}` / `close {"count":0}` / `close {"count":1}`）见 `41.6.0_适配报告.md`。

## 一、它和两个参考模块的关系

| | Dyvv | FuckMiniappAD | **本工程** |
|---|---|---|---|
| 代码可见性 | 加密载荷 | 明文但被 R8 拆碎 | 明文、分文件、带注释 |
| 框架 | 自研 native hook | YukiHookAPI | 原生 Xposed API（依赖最少，最好读） |
| 版本策略 | 白名单硬门 | 无判断 | **三档：VERIFIED / PROBE / DISABLED** |
| 装配时机 | 双注入点 | `handleLoadPackage` 盲装 | `Instrumentation.callApplicationOnCreate` 拿到 Context/版本后再装 |
| L1 与 T5 | 未知 | 同时开，互相打架 | **L1 只关展示位，激励位留给 T5** |
| 幂等 | 未知 | 无 | 有（3 秒窗口，防重复发奖） |
| 时序 | 未知 | `post(close)` 后立刻同步 callback | show→close→callback 同一主线程任务内顺序执行 |
| 反射性能 | native | 每次 `getMethods()` | Method 缓存 |
| 可观测性 | 黑盒 | 安装时一行汇总 | 每层日志 + 探测模式 + 安装汇总 |
| 一键停 | `dpi` 开关 | 无 | `touch /data/local/tmp/adskip.off` |

---

## 二、目录结构

```
AdSkipRef/
├─ settings.gradle / build.gradle / gradle.properties
├─ xposed-stub/                 ← 本地 Xposed API 桩（compileOnly，不会打进 apk）
└─ app/
   ├─ build.gradle
   └─ src/main/
      ├─ AndroidManifest.xml     xposedmodule / description / minversion / scope
      ├─ assets/xposed_init      入口类名
      ├─ res/values/arrays.xml   xposed_scope = com.ss.android.ugc.aweme
      └─ java/com/example/adskip/
         ├─ ModuleEntry.java     入口：进程白名单、kill switch、bootstrap
         ├─ HookInstaller.java   装配器：按版本档位决定装什么、能不能改行为
         ├─ core/
         │  ├─ Logx.java         统一 TAG 的日志
         │  ├─ KillSwitch.java   文件式一键停
         │  ├─ HostVersion.java  版本三档表
         │  └─ HookUtil.java     找类 / hookAllMethods / 安装汇总
         └─ ad/
            ├─ Targets.java      所有"会随版本变的名字"集中在这
            ├─ AdReflect.java    emit / success / error / readState（带缓存）
            ├─ CapabilityGate.java  L1：只关展示位
            ├─ DataPatcher.java     T1/T2/T3：时长字段置 0
            ├─ StateForger.java     T5：主干，伪造 show→close + 成功回调
            └─ RequestBlocker.java  L2：兜底拦截
```

### 数据流

```
抖音启动
  └─ Instrumentation.callApplicationOnCreate
       └─ HookInstaller.install(cl, app, versionCode, process)
            ├─ HostVersion.mode(code) → VERIFIED / PROBE / DISABLED
            ├─ (PROBE)  Targets.probe()  只打印类在不在
            ├─ CapabilityGate   展示位 isSupportAd → false
            ├─ DataPatcher      effective_inspire_time / inspire_time_max / effectTime → 0
            ├─ StateForger      广告 show 时伪造 show→close(isEnded,count=1) + 成功回调
            └─ RequestBlocker   InterstitialAdFactory.create 等 → 不执行 + onError(16)
```

---

## 三、怎么编译

### 1. 不需要准备任何 jar

工程自带 `xposed-stub` 模块，把 `XposedBridge` / `XposedHelpers` / `XC_MethodHook` / `IXposedHookLoadPackage` / `IXposedHookZygoteInit` / `XC_LoadPackage` 的签名都声明好了，`app` 用 `compileOnly project(':xposed-stub')` 引用：

- 只参与编译，**不会打进 apk**（打进去会和 LSPosed 的实现在同一个类加载器里打架）；
- 所以不需要 `api-82.jar`，也不需要能访问 `api.xposed.info` —— 云端构建只依赖 `google()` 和 `mavenCentral()`。

### 2. 三条编译路径

**A. 只用手機（推荐先试）**：见 `手机GitHub出包手册.md`，网页粘一个 yml + 传一个 zip 就出包。

**B. 本机 Android Studio**：Open 本目录 → AGP 8.5.2 / JDK 17 / compileSdk 34 → Build APK。

**C. 本机命令行**：

```bash
cd AdSkipRef
gradle :app:assembleDebug        # 有 wrapper 就 ./gradlew
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

仓库里已带 `.github/workflows/build.yml`，它做了三件事：装 JDK 17 → 装 Gradle 8.7（不需要 wrapper）→ 如果仓库根目录只有 zip 就先解开再编译，最后把 apk 传成 artifact。

> 说明：本工程在无 Android SDK / 无 JDK 的环境里写成，代码只做过括号与结构自检、**没有真正编译过**。第一次 build 若报 `Could not find com.google.code.gson`，把 `app/build.gradle` 里的 gson 版本换成能拉到的（gson 只做 compileOnly，也可直接从抖音 apk 里提一份）。

---

## 四、怎么装、怎么看日志

```bash
# 1. 安装
adb install -r app-debug.apk

# 2. LSPosed 里启用模块，作用域只勾「抖音」
#    （模块自己声明了 xposedscope，一般会自动勾上）

# 3. 强制停止抖音，让模块重新注入
adb shell am force-stop com.ss.android.ugc.aweme

# 4. 只看本模块的日志
adb logcat -c && adb logcat -s AdSkipRef

# 5. 打开抖音 → 进任意小游戏 → 触发一次激励视频
```

### 第一次跑，你该看到的日志

```
AdSkipRef: bootstrap hook installed on process=com.ss.android.ugc.aweme
AdSkipRef: host versionCode=41609900 mode=PROBE process=com.ss.android.ugc.aweme
AdSkipRef: [probe] capability_game com.minigame.merge.miniapphost.ad.AbsBdpAdDependService -> FOUND
AdSkipRef: [probe] game_ad_manager com.minigame.merge.miniapp.ad.GameAdManagerService -> FOUND
AdSkipRef: [probe] lynx_data X.1BzY -> missing          ← 混淆名变了，就是这种提示
AdSkipRef: === install summary === active=false L1_gate=2 T1T2T3_patch=1 T5_forge=1 L2_block=1 | ...
```

**PROBE 模式不改任何行为**，只看命中情况。确认全命中、行为正常后，把该版本号加进 `HostVersion.VERIFIED`，重装即可真正生效。

### 一键停

```bash
adb shell "su -c 'touch /data/local/tmp/adskip.off'"   # 停
adb shell "su -c 'rm /data/local/tmp/adskip.off'"      # 恢复
# 改完 force-stop 抖音再打开
```

---

## 五、代码怎么读（按重要性排序）

1. **`ad/StateForger.java`（117 行）** —— 整个方案的主干，也是最值得学的部分。核心只有三句：读状态 → 造 `{count:1,isEnded:true}` → 在同一主线程任务里发 `show`、发 `close`、调成功回调。
2. **`ad/AdReflect.java`（167 行）** —— 为什么必须全反射：广告对象是宿主内部类，方法名还是混淆的（`LIZIZ`/`LJ`/`onError`）。注意里面的 `Method` 缓存，这是原版没有、但真机上很影响帧率的东西。
3. **`HookInstaller.java` + `core/HostVersion.java`（96 行）** —— 三档模式是"长期能用"的关键：新版本先探测、验证过再放开、出问题能停。
4. **`ad/CapabilityGate.java`（64 行）** —— 看它怎么避开原版的坑：`Targets.isDisplaySlot()` 过滤掉激励位。
5. **`ad/DataPatcher.java`（175 行）** —— 兜底层，顺便可以学"同一个补丁要写 Gson 和 org.json 两份"这种脏活。
6. **`ad/Targets.java`（134 行）** —— 所有易变名字集中在这，改版只改这一个文件。

### 三个常见改动

**① 加一个广告位到"可关"名单**

`Targets.DISPLAY` 里加名字（必须和 `isSupportAd` 传进来的字符串完全一致，先看 PROBE 日志里打印的 `slot=` 值）。

**② 混淆名变了（T5 不生效）**

看 PROBE 日志里 `game_ad_manager ... -> missing`，说明类名或方法名改了。改 `Targets.CLS_GAME_AD_MANAGER` / `StateForger.install()` 里的方法名。定位方法：在抖音里触发一次广告，用 `jadx` 搜 `LJJLIIIIJ` 附近的类，或 hook `GameAdManagerService` 的父类打印。

**③ T5 开了以后小游戏卡在"广告加载中"**

说明 `LJJLIIIIJ` 这个方法本身承担了"创建广告对象"的职责，被 `setResult(null)` 拦掉后业务拿不到对象。按顺序试：

```java
// StateForger 顶部
private static final boolean BLOCK_ORIGINAL = false;   // ① 不拦原方法，只伪造事件
```
② 还卡 → 改成 `afterHookedMethod`（让原方法先跑，再补事件）
③ 还卡 → 关掉 T5，只留 T1/T2/T3（时长置 0），至少广告从 30 秒变 0 秒

### 排错表

| 症状 | 可能原因 | 处理 |
|---|---|---|
| 完全没日志 | 模块没启用 / 作用域没勾 / 没重启抖音 | 检查 LSPosed 作用域，`am force-stop` 后重开 |
| 只有 bootstrap 日志，没有 install summary | `callApplicationOnCreate` 没被调到（宿主换了启动路径） | 改挂 `Application.attach(Context)`，或退回 `handleLoadPackage` 直接装 |
| `class not found` 一片 | 版本升级，类名改了 | 用 jadx 重找类名，更新 `Targets` |
| `install summary` 全 0 | 版本号读到 -1（被 `DISABLED` 兜住） | 看 `host versionCode=` 那行；-1 说明 `getPackageInfo` 失败，检查包名常量 |
| T5 命中但游戏没反应 | 业务侧不认状态事件，只认网络回调 | 只留数据置零（T1/T2）路线 |
| 重复发奖 / 奖励异常 | 幂等窗口太短，同一 adObj 被多次触发 | 调大 `DEDUP_WINDOW_MS` |

---

## 六、已知限制（诚实清单）

- **只有 T5/T1/T2/T3/L1/L2 六组钩子**，没有实现 T4（`X.1C5L` 计时器）：原模块那一组也没完全还原，先留空。
- `Targets.CLS_AD_REQUEST` 是空的：`requestExcitingVideo` / `createRewardVideoAdFragment` 所在类在原模块里没暴露，需要你自己从 PROBE 日志或堆栈里补。
- **`BLOCK_ORIGINAL` 是经验值**：不同版本 `LJJLIIIIJ` 的语义可能不同（"展示广告" vs "回调派发"），必须实测。
- 没有做反检测（Xposed 检测、`/proc/self/maps` 扫描），在强检测环境下会被发现 —— 这也是它只适合学习的原因。
- 服务端若做曝光上报对账、奖励频次校验，伪造的 `isEnded/count` 会被识别，这是原理层面的天花板，改代码解决不了。

---

## 七、如果继续往下做（可选方向）

1. **加真实曝光上报的"对齐"**：有些版本会校验"是否有曝光打点"，可以顺带伪造一次 `onAdShow` 网络事件（风险更高，不建议）。
2. **自动定位混淆名**：写一个离线脚本，扫抖音 apk 的 dex，按"方法名 + 参数个数 + 调用方"打分，自动生成 `Targets` 候选，省掉每次手工找。
3. **配置化**：把 `Targets` 和 `HostVersion` 抽成 assets 里的 json，改名单不用重新编译（Dyvv 的 `hkp/config.json` 思路）。
4. **多宿主适配**：把 `HOST_PKG`、类名表抽成 profile，同一套骨架可以套到别的带小游戏的 App 上。
