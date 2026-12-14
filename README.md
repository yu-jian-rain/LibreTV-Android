# LibreTV Android 本地版

> 内置运行环境的 LibreTV 安卓客户端。**不需要服务器，开箱即用。**

基于 [LibreSpark/LibreTV](https://github.com/LibreSpark/LibreTV) 重构，遵循 **AGPL-3.0** 协议。

---

## 特性

| 功能 | 说明 |
|---|---|
| **本地自包含** | APK 内置 Node.js 运行时 + LibreTV 服务端，全部跑在手机本地 |
| **零配置** | 打开即用，无需填写服务器地址 |
| **内置 7 条点播源** | 暴风 / 量子 / 红牛 / 光速 / 非凡 / 魔都 / 极速 |
| **内置 2 条直播源** | IPTV-中国（约 160 频道）、中国IPTV（约 70 频道） |
| **底部切换** | 点播 / 直播 一键切换 |
| **全屏播放** | 支持横屏沉浸式全屏 |
| **平板适配** | 按屏幕宽度自动缩放界面 |
| **Android 15/16** | targetSdk 35，适配 edge-to-edge |
| **云更新** | 从 GitHub Releases 检查新版本 |
| **退出清理** | 自动清除片源缓存，保留观看记录与搜索历史 |

---

## 架构

```
┌─────────────────────────────────────────┐
│  MainActivity（WebView）                 │
│      ↓ http://127.0.0.1:18080           │
├─────────────────────────────────────────┤
│  NodeService（ProcessBuilder 子进程）    │
│      ↓ 启动                              │
│  libnodejs.so (Node 24 · Termux 版)      │
│      ↓ 运行                              │
│  server.js (Next.js 15 standalone)       │
└─────────────────────────────────────────┘
```

**关键技术点：**

1. **node 二进制放进 `jniLibs/arm64-v8a/libnodejs.so`**
   Android 10+ 禁止从数据目录执行 ELF，但 `nativeLibraryDir` 例外。
   把 node 伪装成 native 库，系统安装时解压到可执行目录。

2. **依赖库按 SONAME 重命名**
   `libicuuc.so.79.1` 的 SONAME 是 `libicuuc.so.79`，
   文件名必须等于 SONAME，否则动态链接器找不到。

3. **用 ProcessBuilder 而非 JNI**
   node 作为独立子进程运行，退出不影响宿主进程。

4. **服务端补丁**（`server.js` 头部注入）
   - 关闭 TLS 证书校验（本机网络环境需要）
   - 放行 SSRF 检查

---

## 目录结构

```
app/src/main/
├── AndroidManifest.xml
├── java/is/an/org/libretv/app/
│   ├── MainActivity.java        主界面、全屏、平板适配
│   ├── NodeService.java         启动 node 子进程
│   ├── AnnouncementActivity.java 更新公告
│   ├── PlaybackBoost.java      直播播放增强
│   ├── WebStorageGuard.java     退出清理片源缓存
│   └── UpdateChecker.java       GitHub 云更新
├── res/                         图标与主题
└── assets/
    ├── default_sources.json     内置点播源
    ├── default_live_sources.json 内置直播源
    └── libretv-server.tar       服务端包（需自行准备）
```

---

## 构建

### 依赖

- Android SDK（`aapt` / `zipalign` / `apksigner`）
- JDK 17+
- NDK（可选，仅用于编译 native 桥接）

### 需要自行准备的文件

以下大文件不在仓库中，需自行获取后放到对应位置：

| 文件 | 来源 | 放置位置 |
|---|---|---|
| `libnodejs.so` | [Termux nodejs-lts](https://packages.termux.dev/) aarch64 deb | `jniLibs/arm64-v8a/` |
| 依赖库（icu/crypto/ssl 等） | 同上 | `jniLibs/arm64-v8a/` |
| `libretv-server.tar` | [LibreTV Releases](https://github.com/LibreSpark/LibreTV/releases) standalone 包 | `assets/` |

### 一键构建

```bash
# 1. 生成 R.java
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I $ANDROID_JAR

# 2. 编译 Java
javac -source 8 -target 8 -classpath $ANDROID_JAR -d build/classes \
  build/gen/is/an/org/libretv/app/R.java src/is/an/org/libretv/app/*.java

# 3. 转 dex
d8 --release --min-api 23 --lib $ANDROID_JAR --output build/ \
  $(find build/classes -name '*.class')

# 4. 打包
aapt package -f -M AndroidManifest.xml -S res -A assets -I $ANDROID_JAR \
  -0 so -0 tar -F build/unsigned.apk build/apk/

# 5. 对齐与签名
zipalign -f -p 4 build/unsigned.apk build/aligned.apk
apksigner sign --ks release.jks --out app-release.apk build/aligned.apk
```

---

## 云更新

`UpdateChecker.java` 从 GitHub Releases API 读取最新版本：

```
GET https://api.github.com/repos/<owner>/<repo>/releases/latest
```

比较 `tag_name` 与当前 `versionName`，有新版即弹窗提示，点击跳转到下载页。

**发布新版本的步骤：**

1. 改 `AndroidManifest.xml` 的 `versionName` / `versionCode`
2. 提交并打 tag：`git tag v1.1 && git push --tags`
3. 在 GitHub 创建 Release，上传 APK，填写更新说明
4. 旧版本 App 启动时会自动检测到

---

## 已知限制

| 项 | 说明 |
|---|---|
| 仅 arm64 | node 运行时是 aarch64 版 |
| 10bit HEVC | 部分直播源用 Main10 编码，设备软解不支持，会提示换源 |
| 中文 EPG | 公开的 XMLTV 源已失效，节目单为空 |

---

## 致谢

- [LibreSpark/LibreTV](https://github.com/LibreSpark/LibreTV) — 原始项目
- [nodejs-mobile](https://github.com/nodejs-mobile/nodejs-mobile)
- [Termux](https://termux.dev/) — node 二进制来源
- [iptv-org](https://github.com/iptv-org)

---

---

## 反馈

| 渠道 | 地址 |
|---|---|
| **Bug 反馈** | [提交 Issue](https://github.com/yu-jian-rain/LibreTV-Android/issues/new?template=bug_report.md) |
| **功能建议** | [提交 Issue](https://github.com/yu-jian-rain/LibreTV-Android/issues/new?template=feature_request.md) |
| **全部 Issues** | [查看](https://github.com/yu-jian-rain/LibreTV-Android/issues) |

反馈时建议提供：设备型号、Android 版本、复现步骤、日志（如有）。

App 内入口：**退出弹窗 → 反馈问题**

## 协议

AGPL-3.0-or-later

本项目仅聚合第三方公开接口，不存储、不制作任何视频内容。
内容合法性由对应数据源负责。
