<div align="center">

<img src="app/src/main/res/drawable-nodpi/ic_launcher_art.png" width="88" height="88" alt="清欢账本图标" />

# 清欢账本

**打开智记，说一笔账。**  
离线优先的 Android 个人记账应用——以 AI 对话驱动全账本能力，账本加密留在手机本地。

[![Release](https://img.shields.io/badge/Release-v2.5.0-2E6F64?style=flat-square)](https://github.com/emmmdty/QingHuan/releases)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(arm64--v8a)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/emmmdty/QingHuan/releases)
[![Stack](https://img.shields.io/badge/Kotlin%202.5-Compose%20M3%20%C2%B7%20SQLCipher-7F52FF?style=flat-square)](docs/design.md)
[![License](https://img.shields.io/badge/License-Apache--2.0-blue?style=flat-square)](LICENSE)

[核心亮点](#核心亮点) · [试着这样问](#试着这样问) · [安全确认](#三层安全确认) · [四套东方主题](#四套东方主题) · [快速上手](#快速上手) · [源码构建](#源码构建) · [2.5.0 发布说明](docs/releases/2.5.0.md)

</div>

![清欢账本全景预览](docs/media/hero-showcase.png)

> **下载正式版**：前往 [GitHub Releases](https://github.com/emmmdty/QingHuan/releases) 获取 `arm64-v8a` 同签名 APK，旧版可直接覆盖升级保留数据。无需注册账号，免费完整导出，单一人民币记账。

---

## 核心亮点

- **智记主入口 × 完整手工并行**：记账、查流水、退款冲减、批量改分类、合并账户、多期资产盘点、周期/模板/AA 与预算主题切换均可自然语言调度；同时完整保留「账单 / 统计 / 智记 / 资产 / 我的」五栏手工体验与物品均摊、订阅管理。
- **本机算账，不上传整库**：模型仅发起结构化工具调用，手机在本地 Room + SQLCipher 数据库按分精确汇总，只返回最小结果或候选行。
- **三层确认护栏**：信息齐全的单笔入账直接落库并可一键撤销；多笔消费、批量改账与资产盘点先核对再执行；账户合并与清空回收站须锁定弹窗两步确认。
- **离线优先 + 自带密钥（BYOK）**：外部 AI 默认关闭，纯离线即可用手工与本地基础指令；联网支持 OpenCode Go、DeepSeek 官方及任意 OpenAI 兼容接口，不内置任何密钥。

---

## 试着这样问

| 场景 | 对智记说 | 本机执行与核对 |
| --- | --- | --- |
| **单笔记账** | `午饭 28 元，微信付的` | 直接入账，卡片支持一键撤销或修改 |
| **多笔草稿** | `早餐 8 元，地铁 4 元，现金付` | 生成待核对草稿，支持全部入账或直接说「取消这两笔草稿」 |
| **精确查账** | `这个月打车花了多少？再减去昨天的报销` | 本机按分计算净支出并联动冲减，不靠模型口算 |
| **批量整理** | `把上周全部滴滴打车改成交通出行` | 预览影响笔数，确认后批量修改且支持整批撤销 |
| **账户合并** | `把旧卡合并到主储蓄卡，保留主储蓄卡` | 锁定弹窗两步核对，原子重指向全部关联流水 |
| **资产与设置** | `记录盘点：零钱通 500，余额宝 300` / `切到玄天星象主题` | 核对后落库或即时生效，支持卡片撤销 |

---

## 三层安全确认

![单笔可撤销，多笔先核对，高风险二次确认](docs/media/confirm-flow.png)

---

## 四套东方主题

![云岫玉露、玄天星象、素笺道卷、青碧琉璃四套主题预览](docs/media/themes-showcase.png)

| 云岫玉露 · 日间主打 | 玄天星象 · 夜间主打 | 素笺道卷 · 人文纸卷 | 青碧琉璃 · 流体琉璃 |
| :---: | :---: | :---: | :---: |
| 玉雾底色 · 青瓷环图 · 开元通宝中轴 | 深墨夜空 · 24 节气星盘 · 浑天星仪 | 暖宣纸 · 细墨框 · 五龙玉玺悬印 | 高透白玉卡 · 冷光描边 · 琉璃云纹玉璧 |

---

## 快速上手

1. **安装即用**：安装 `arm64-v8a` 正式 APK，进入 **智记** 即可离线体验本地指令；点底部栏或输入栏左侧按钮随时切入完整手工记账。
2. **配置模型（可选）**：点顶栏 **本地规则** 或进入 **我的 → AI 与语音 → AI 服务商**，按需填写自己的凭据：
   - **OpenCode Go**：内置 `deepseek-v4.1-flash`、`hy4-flash` 预设
   - **DeepSeek 官方**：内置 `deepseek-chat` 预设
   - **自定义接口**：任意 HTTPS 的 OpenAI 兼容服务
3. **开启联网（可选）**：在 **我的 → 隐私安全** 核对发送范围后手动打开 **启用外部 AI**。

> **隐私边界**：全部账本与对话保存在本机加密库；文字请求仅按已勾选范围发送；手选图片与账单文件每次外发前逐次预览确认；联网失败不静默切本地，不擅自写库。细则见 [隐私与数据边界](docs/privacy.md)。

---

## 源码构建

环境要求：JDK 17+、Android SDK 37.1、PowerShell 7（可选原型检查需 Node.js 20+ 与 Microsoft Edge）。

```powershell
# 1. 构建调试包（app/build/outputs/apk/debug/app-debug.apk）
.\gradlew.bat :app:assembleDebug

# 2. 运行全量项目规则（R01–R19）、反例与全模块单测
pwsh -NoProfile -File scripts/agent_acceptance.ps1

# 3. 运行 Android Lint
.\gradlew.bat :app:lintDebug
```

> 调试包与正式发布包签名不同；升级已有正式版请使用同签名 APK 直接覆盖安装，勿卸载或清数据。

---

## 文档导航

[发布说明（v2.5.0）](docs/releases/2.5.0.md) · [更新记录](docs/CHANGELOG.md) · [AI 全项目能力清单](docs/ai-capability-audit.md) · [架构与设计约定](docs/design.md) · [v7 设计系统](docs/design-system-v7.md) · [隐私与数据边界](docs/privacy.md) · [真实模型评测](docs/external-model-eval.md) · [测试手册](docs/testing.md) · [Apache-2.0](LICENSE)
