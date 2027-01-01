# 清欢账本交互原型

原型展示四套主题、24 个页面与弹窗，支持空账本、模拟数据和横屏双栏。实际界面以 Android 为准，见[设计系统与页面映射](../docs/design-system-v7.md)。

## 构建与验收

安装 Node.js 20+ 和 Microsoft Edge。在仓库根目录执行以下命令。

```powershell
npm --prefix design-demos ci --ignore-scripts --no-audit --no-fund
npm --prefix design-demos test
```

测试从 `v7/` 源码、Android 的吉祥物、内置目录和锁定的 React 依赖生成 `design-demos/redesign-v7.html`，核对 Android 图标表，再用 Edge 离线验证布局和交互。生成的 HTML 可直接打开，无需提交。只构建时运行 `npm --prefix design-demos run build`。

- 修改矢量图标后执行 `node design-demos/tools/build_android_motifs.mjs`，检查 `IconPaths.kt` 的差异。服务商图标来自 `@lobehub/icons-static-svg`，见 `v7/provider-logos.json`。
- 如需截图，构建后执行 `node design-demos/tools/verify_v7.mjs --screenshots`。仅使用合成数据，截图留在本地。
