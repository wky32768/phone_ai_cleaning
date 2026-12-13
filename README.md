# 智清 AI (CleanMind AI) — Android AI 智能空间清理软件

借助大模型的工具调用（Tool Calling）与多模态视觉能力，让 AI 像在电脑上一样“看清”你手机里的存储结构、目录体积、大文件、重复文件、垃圾缓存、App 占用以及相册废片，并生成**人类可控、带安全回收站**的清理方案。

## 核心功能

1. **AI 目录侦探 Agent（像电脑端 AI 一样查手机空间）**
   - 内置 9 个只读/建议类本地工具：`get_storage_overview`、`list_directory`、`find_large_files`、`find_duplicates`、`find_junk_candidates`、`search_files`、`inspect_file_info`、`get_app_storage_ranking`、`propose_cleanup_plan`。
   - 实时展示 AI 的每一步工具调用轨迹，自动生成带风险等级（`安全可删` / `谨慎确认` / `高风险`）的清理清单卡片。
   - **绝不静默删除任何文件**，全部交由用户在「清单」页面确认后移入安全回收站或永久删除。
2. **AI 视觉识图清理（多模态相册瘦身）**
   - 自动提取「屏幕截图」「大图照片」「连拍相似照」候选池，内存内压缩为 512px 缩略图批量发送给多模态模型。
   - 识别过期验证码截图、快递取件码、模糊误拍和连拍废片，可视化网格一键勾选清理。
3. **空间全景仪表盘 & WizTree 式目录占用树**
   - 一键全盘扫描，统计视频/图片/音频/文档/APK/压缩包/缓存占比。
   - 三阶段高速重复文件比对（大小 -> 头尾抽样哈希 -> 强哈希验证）。
   - 支持**一键导出 Markdown 空间诊断报告**，可直接发给电脑端 AI 零 API 费用做深度分析。
4. **应用空间排行 & Shizuku / SAF 深度扫描引导**
   - 基于 `StorageStatsManager` 查看每个 App 的「本体 / 数据 / 缓存」占用，一键直达系统清缓存页面。
   - 自动检测 Shizuku 服务状态，并支持通过 Android SAF (`ACTION_OPEN_DOCUMENT_TREE`) 授权扫描 `Android/data` 子目录或外置存储。
5. **安全回收站与核心目录硬保护**
   - 默认先移入软件内安全回收站（`.CleanMindTrash`，自动写入 `.nomedia` 不污染相册），支持一键还原或清空彻底释放空间。
   - 代码级拦截对存储根目录及 `DCIM`、`Download`、`Android/data` 等核心根目录的误删。

## 支持的 AI 接口（App 内右上角设置一键切换）

- **Gemini (OpenAI 兼容)** / **Gemini 原生 REST API**
- **DeepSeek**
- **OpenAI 及任意兼容中转站**
- **通义千问 (DashScope)** / **硅基流动 (SiliconFlow)**
- **局域网本地代理 / Ollama**（支持同一 Wi-Fi 下直连电脑端 HTTP 本地接口）

## 安装与重新编译

- 已编译 APK 位于：`app/build/outputs/apk/debug/app-debug.apk`
- 重新编译命令：
  ```powershell
  .\gradlew.bat testDebugUnitTest assembleDebug
  ```
