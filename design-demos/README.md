# design-demos 索引

> 原型状态、定稿决议与验收记录见 [`docs/STATE.yaml`](../docs/STATE.yaml) 的 `handoff` 与 `features.frontend_redesign_v7`；Compose 1:1 落地契约见 [`docs/design-system-v7.md`](../docs/design-system-v7.md)。

## v7 定稿交互原型

双击 [redesign-v7.html](redesign-v7.html) 查看全部 24 个页面与弹窗、四套主题、双景对照（首次空库 / 个人模拟数据）及横屏折叠双栏（`NavigationRail` + `AdaptiveTwoPane`）。所有界面元素均受 Jetpack Compose 可实现性约束，侧栏附带每个页面的 Android `.kt` 源码映射。

实际入口与交互以 Android 源码为准，差异见 [路线图](../docs/roadmap.md)。

## 构建与验收

- 源码位于 `design-demos/v7/`（`ReviewV7.jsx`、`review-v7.css`、`v7-base-runtime.jsx`、`v7-base.css`、`v7-mascot.js`），完全独立于历史原型，内嵌离线 React/ReactDOM 运行库与系统字体，CSP 锁死 `connect-src 'none'`。
- 使用 Node.js 20+ 与 Microsoft Edge。在仓库根目录执行以下命令。首次安装使用锁文件，之后回归可离线执行。

```powershell
npm --prefix design-demos ci --ignore-scripts --no-audit --no-fund
npm --prefix design-demos test
```

- 测试先在内存中重建 HTML 与 Android 图标表，逐项核对提交的产物，再启动 Edge，不改基准。改动源码后用 `npm --prefix design-demos run build` 更新 HTML。已有离线缓存仍可传给 `build_v7.mjs`，脚本会检查 React、许可与 Babel 文件的哈希。
- 修改图标后执行 `node design-demos/tools/build_android_motifs.mjs` 并审查 `IconPaths.kt` 差异。仅在需要更新参考图时执行 `node design-demos/tools/verify_v7.mjs --screenshots`。

- 服务商图标来自 `@lobehub/icons-static-svg`，已内嵌至 `v7/v7-mascot.js`。构建无需单独的 SVG 副本。
- `tools/build_android_motifs.mjs`：134 款矢量图标转 Android Compose `PathParser` 脚本
- `screenshots/v7/` 是 `node design-demos/tools/verify_v7.mjs --screenshots` 生成的临时验收产物，不纳入版本库。

## 隐私

原型里的账户、关联人、账本名均为匿名样例，不含真实交易对方或个人账单明细。
