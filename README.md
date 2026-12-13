# 智清 AI (CleanMind AI) — Android AI 智能空间清理软件

借助大模型的工具调用（Tool Calling）与多模态视觉能力，让 AI 像在电脑上一样“看清”你手机里的存储结构、目录体积、`Android/data` 隐藏缓存、微信/QQ/录屏大户、大文件、重复文件、App 占用以及相册废片。

## v1.2.0 核心功能

1. **填完 API Key 自动拉取并搜索选择模型**
   - 填入 Base URL 与 API Key 后点击「获取可用模型列表」，直接从下拉弹窗中搜索并选择对话模型与视觉模型（支持 OpenAI 兼容 `/models` 与 Gemini 原生 `/v1beta/models`，忘记写 `/v1` 也会自动兜底）。
2. **`Android/data` 隐藏垃圾深度清理（突破 Android 11~15 限制）**
   - **方案 1（推荐，免 Root）**：原生集成 **Shizuku** (`AndroidDataUserService`)，开启无线调试启动 Shizuku 并一键授权后，可直接扫描 `/storage/emulated/0/Android/data` 下所有应用目录，一键标红清理缓存/日志目录以及**已卸载应用残留目录**，并同步向 AI 侦探开放查看权限。
   - **方案 2（免 Shizuku 尝试）**：提供 SAF 直达指定 App（微信/QQ/B站/抖音/小红书/Telegram）`Android/data/<pkg>` 的快捷授权入口。
3. **直观「标红待删 + 删前一轮确认」清理流**
   - 全应用统一交互：选中要删的文件/目录/照片即**标红高亮**，点击「去确认删除」弹出汇总确认弹窗，确认后立即直接删除释放磁盘空间（回收站改为可选开关）。
4. **微信 / QQ / 录屏 / 下载大户专项 & 文件直接预览**
   - 专项汇总微信、QQ、手机录屏、短视频缓存、浏览器/网盘下载的大文件。
   - 大文件雷达支持按类型筛选（视频/图片/APK/压缩包/文档）和排序（体积最大/最久未动），并支持图片内嵌放大预览与视频/文档一键调用系统播放器预览。
5. **应用空间排行（适配国产 ROM）**
   - 自动合并 `PackageManager` 与桌面应用列表，支持 APK 体积兜底估算，并针对小米/HyperOS/OPPO/vivo/华为「获取应用列表」隐私限制提供诊断与一键跳转权限页。
6. **版本显示、应用内检查更新与固定开发签名**
   - 界面与设置页显示当前版本号并内置 GitHub Releases「检查更新」。
   - 使用固定开发签名（`app/cleanmind-dev.jks`，仅用于开源测试包同签覆盖升级），自 `v1.2.0` 起每次新版可直接覆盖安装，不丢失已配置的 API Key。

## 下载与重新编译

- **GitHub Releases（手机直接下）**：https://github.com/wky32768/phone_ai_cleaning/releases/latest
- 本地重新编译：
  ```powershell
  .\gradlew.bat testDebugUnitTest assembleDebug
  ```
