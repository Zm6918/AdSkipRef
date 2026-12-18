# 只用手机，在 GitHub 上把 AdSkipRef 编成 APK

全程不需要电脑。编译在 GitHub 的服务器上完成，手机只负责"传文件"和"下载成品"。

---

## 一、先选路线

| 路线 | 手机上要做的事 | 耗时 | 说明 |
|---|---|---|---|
| **A. zip 直传（推荐）** | 网页建 1 个 yml + 上传 1 个 zip | 5 分钟 | 不用装任何 App，不用 token |
| B. Termux 传整个工程 | 装 Termux + git push | 15 分钟 | 适合以后经常改代码 |

两条路线的编译环节完全一样，都是 GitHub Actions 跑 `gradle :app:assembleDebug`。

---

## 二、路线 A：zip 直传（手机网页，5 步）

### 第 1 步：建一个空仓库

手机浏览器打开 `github.com` → 右下 `+` → **New repository** → 名字随便，比如 `adskip` → 选 **Public** → 勾 **Add a README file** → Create。

> Private 也能用 Actions（每月 2000 分钟免费额度），但 Public 更省心。

### 第 2 步：建编译脚本（唯一的"手打"环节）

仓库页 → **Add file** → **Create new file** → 文件名框里输入：

```
.github/workflows/build.yml
```

（输入斜杠会自动建目录。）然后把下面这份**完整复制**进去：

```yaml
name: build
on: [push, workflow_dispatch]
permissions:
  contents: read
jobs:
  apk:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.7'
      - name: Build
        run: |
          set -e
          if [ ! -f app/build.gradle ]; then
            ls *.zip >/dev/null 2>&1 || { echo "仓库里既没有工程目录也没有 zip"; exit 1; }
            unzip -q -o *.zip
          fi
          P=.
          if [ ! -f app/build.gradle ]; then
            [ -f AdSkipRef/app/build.gradle ] && P=AdSkipRef
          fi
          echo "PROJ=$P" >> "$GITHUB_ENV"
          gradle -p "$P" :app:assembleDebug --no-daemon --stacktrace
      - uses: actions/upload-artifact@v4
        with:
          name: AdSkipRef-debug-apk
          path: ${{ env.PROJ }}/app/build/outputs/apk/debug/*.apk
          if-no-files-found: error
          retention-days: 30
```

拉到底 → **Commit changes**。

这个脚本的聪明处：仓库里没有工程目录时，它会自动把根目录的 zip 解开再编译 —— 所以手机上只要传一个压缩包就够，不用一个文件一个文件传。

### 第 3 步：上传工程 zip

仓库页 → **Add file** → **Upload files** → 选手机里的 `AdSkipRef.zip` → 底部 **Commit changes**。

（`AdSkipRef.zip` 就是你收到的那个压缩包，里面已经包含 `xposed-stub` 桩模块，**不再需要 api-82.jar**。）

### 第 4 步：看它自己编译

上传会自动触发构建。仓库页顶部 **Actions** 标签 → 点最新那条 `build`：

- 黄点 = 排队/进行中（首次 3~5 分钟，要下 Gradle 和 AGP 依赖）
- 绿勾 = 成功
- 红叉 = 失败，点进去 → 展开红色那一步 → 拉到底看报错（对照第六节）

想手动重跑：Actions → 左侧 `build` → 右上 **Run workflow**。

### 第 5 步：下载并安装

成功的运行页面**最底部** → `Artifacts` → 点 **AdSkipRef-debug-apk** → 下载得到一个 zip。

手机文件管理器里解压 → 里面是 `app-debug.apk` → 点它安装 → 允许"安装未知应用"。

> GitHub 的 artifact 必须登录才能下载，用同一个账号的手机浏览器就行。

---

## 三、路线 B：Termux 推整个工程（以后要频繁改代码时用）

```bash
pkg update -y && pkg install -y git unzip
git config --global user.name "你的名字"
git config --global user.email "你的邮箱"
termux-setup-storage                      # 弹窗允许访问手机存储

mkdir -p ~/adskip && cd ~/adskip
unzip ~/storage/downloads/AdSkipRef.zip   # 路径按你实际下载位置改
cd AdSkipRef

git init -b main
git add . && git commit -m "41.6.0 adapt"
git remote add origin https://github.com/你的用户名/adskip.git
git push -u origin main
```

push 会要密码，**GitHub 早就不认账号密码了**，要 Personal Access Token：

1. 手机浏览器 → `github.com/settings/tokens` → **Generate new token (classic)**
2. 有效期选 30 天，勾两个权限：**`repo`** 和 **`workflow`**
3. 生成后复制那串 `ghp_...`，push 时 username 填用户名、password 粘 token

> ⚠️ 必须勾 `workflow`。工程里带 `.github/workflows/build.yml`，缺这个权限会报
> `refusing to allow a Personal Access Token to create or update workflow`。

---

## 四、装好之后：手机上完成整套闭环

模块没有界面，装完不要点开它。

1. **LSPosed 管理器 → 模块** → 勾选启用 `AdSkipRef`
2. **作用域**：勾选「抖音」（`com.ss.android.ugc.aweme`）。
   manifest 里已声明 `xposedscope`，正常会自动勾好。
   41.6.0 的小游戏跑在 `:minigame` 子进程，LSPosed 勾"应用"就覆盖它的所有进程，不用单独选。
3. **强行停止抖音 → 重新打开**（不是切换后台，要真的停掉）
4. **LSPosed → 日志**，筛 `AdSkip`，正常应该看到：

```
[probe] game_mgr com...GameAdManagerService -> FOUND
[probe] game_ad_obj LX/0UN0 -> FOUND
hooked ...GameAdManagerService.* x17
T5 mode=OBSERVE hooked=...
```

全是 `missing` → 版本不对，先核对抖音是 `versionCode 410601`。

---

## 五、OBSERVE → FORGE：手机上改两行就重出一版

工程默认 `MODE = OBSERVE`，只观察不伪造。原因：41.6.0 的 `isEnded` 这个 key 已经彻底没了，照抄老 payload 大概率不生效。

**① 抓真实事件**

进抖音小游戏 → 点"看视频得奖励" → **完整看完一次**（这次是真的看）。日志里会出现：

```
[observe] T5-game LJJIIJZLJL state=show adObj=LX/0UN0
[spy] spy-game LIZIZ state=show  payload={"xxx":...}
[spy] spy-game LIZIZ state=close payload={"reward_finish_success_cnt":1,...}
```

把 `state=close` 那条的 `payload={...}` 整段复制下来。

**② 网页改代码（不用装任何编辑器）**

仓库 → `app/src/main/java/com/example/adskip/ad/StateForger.java` → 右上铅笔 → 改两处：

- 找到 `buildPayload()`，把里面的 key 换成刚抄到的那份
- 把 `private static final Mode MODE = Mode.OBSERVE;` 改成 `Mode.FORGE`

→ **Commit changes** → Actions 自动重编（有缓存，约 1~2 分钟）→ 重新下 artifact → 覆盖安装 → 强停抖音 → 再进小游戏点一次。

日志出现 `forged show=true close=true cb=true` 就是通了。

> 这就是手机路线的最大好处：**改一行 → 自动编译 → 覆盖安装**，整个循环都在手机上，不用碰电脑。

---

## 六、报错对照表

| 现象 | 原因 | 处理 |
|---|---|---|
| `refusing to allow a Personal Access Token ...workflow` | token 缺 `workflow` 权限 | 重新生成，勾 `repo` + `workflow` |
| `Android Gradle plugin requires Java 17` | JDK 版本错 | 用手册里的 yml，`java-version: '17'` 别改 |
| `Unsupported class file major version 61` | 同上，Gradle/JDK 错配 | 同上，Gradle 固定 `8.7` |
| `Could not find com.android.tools.build:gradle:8.5.2` | 网络抖动/缓存 | Actions 页面右上 **Re-run jobs** |
| `仓库里既没有工程目录也没有 zip` | zip 没传或名字不对 | 确认根目录有 `AdSkipRef.zip` |
| artifact 下下来是 zip 不是 apk | 正常，artifact 永远是 zip | 解压后取 `app-debug.apk` |
| LSPosed 模块列表里没有 AdSkipRef | 没重启 / 未识别模块 | 重装 → 重启手机 |
| 日志里没有 `AdSkip` | 作用域没勾抖音 / 没强停 | 勾作用域 → 强停重开 |
| `[probe]` 全 missing | 抖音版本不是 41.6.0 | 核对 versionCode = 410601 |
| 有 `[observe]` 但没有 `[spy]` | 没真看广告 / 广告走了别的类 | 真看完一次，把日志发我 |
| `forged show=false` | 事件方法名变了 | 说明 `AdReflect` 没找到发事件的方法，把日志发我 |

---

## 七、为什么不用 GitHub App

GitHub 官方 App 只能看代码、发 issue，**不能上传文件、也不能建仓库**。所有上传动作都得走手机浏览器（建议在 Chrome 里开"桌面版网站"，按钮位置和电脑一致）。

---

## 八、合规提醒

这套东西是"伪造完播/发奖信号"，服务端对账一查就能看出来，**账号有风控风险**。只在自己账号上做学习验证，不要分发、不要拿去刷奖励。
