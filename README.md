# 智清 AI (CleanMind AI) — Android AI 智能空间清理软件

借助大模型的工具调用（Tool Calling）与多模态视觉能力，让 AI 像在电脑上一样“看清”你手机里的存储结构、目录体积、`Android/data` 隐藏缓存、微信/QQ/录屏大户、大文件、重复文件、App 占用以及相册废片。

## v1.4.0 核心功能（融入真机深度清理实战经验）

1. **填完 API Key 自动拉取并搜索选择模型**
   - 填入 Base URL 与 API Key 后点击「获取可用模型列表」，直接从下拉弹窗中搜索并选择对话模型与视觉模型（支持 OpenAI 兼容 `/models` 与 Gemini 原生 `/v1beta/models`，忘记写 `/v1` 也会自动兜底）。
2. **`Android/data` & 系统隐藏垃圾深度清理（突破 Android 11~15 限制）**
   - **方案 1（推荐，免 Root）**：原生集成 **Shizuku** (`AndroidDataUserService`)，开启无线调试启动 Shizuku 并一键授权后：
     - **一键清空全机所有 App 缓存**（`pm trim-caches` + 外部 `cache` 扫除，实测单次可释放数 GB，不丢聊天记录/登录态）。
     - 内置 **30+ 条真机实战国产 App 隐藏垃圾规则**（小米相册 `gallery_disk_cache`、QQ 音乐 `DataTransport`/`res_platform`、钉钉 `xcdn_apk`、微信非聊天临时缓存 `wxanewfiles`/`web_preload_image`/`textstatus`、QQ `msflogs`、高德 SDK 重复缓存 `amap`/`babel_amapcn`、隐藏旧 APK 与日志等），支持已卸载应用残留一键标红，并适配 Android 14 `0700` 目录部分可删容错。
     - 自动扫描并支持清理普通软件完全看不见的 **系统隐藏 Bugreport 日志包**（`/data/user_de/0/com.android.shell/files/bugreports`）。
     - 在小米/HyperOS/OPPO/vivo/华为限制应用列表时，自动通过 Shizuku `dumpsys diskstats` 获取 100% 完整精确的应用空间排行！
   - **方案 2（免 Shizuku 尝试）**：提供 SAF 直达指定 App（小米相册/微信/QQ/QQ音乐/B站/抖音/小红书）`Android/data/<pkg>` 的快捷授权入口。
3. **大图无损观感瘦身（一张照片都不删！）**
   - 原地压缩 ≥2MB JPG 大图（高清 2560px / 强力 1920px），保留 EXIF 方向与原始拍摄时间，通常节省 60%~80% 空间。
4. **直观「标红待删 + 删前一轮确认」清理流 & 断电/杀后台持久化**
   - 全应用统一「点选标红 = 待删」，确认一轮即直接删除腾出空间；标红清单、AI 对话、识图已审记录与累计释放空间均本地持久化。
5. **微信 / QQ / 录屏 / 下载大户专项 & 文件直接预览**
   - 大文件雷达支持按类型筛选、排序、图片放大预览与视频/文档系统播放预览；AI 回复支持 Markdown 排版渲染。
6. **版本显示、应用内检查更新与固定开发签名**
   - 界面与设置页显示当前版本号并内置 GitHub Releases「检查更新」，使用固定开发签名证书（`app/cleanmind-dev.jks`），后续版本可直接覆盖安装不丢配置。

## 下载与重新编译

- **GitHub Releases（手机直接下）**：https://github.com/wky32768/phone_ai_cleaning/releases/latest
- 本地重新编译：
  ```powershell
  .\gradlew.bat testDebugUnitTest assembleDebug
  ```
