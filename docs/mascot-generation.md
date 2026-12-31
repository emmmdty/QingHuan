# 清欢账本品牌形象生成记录

- 日期：2026-12-20
- 工具：Codex CLI 内置 imagegen（Codex CLI `codex exec`，模型会话 `gpt-6.3-astra`；内置 `image_gen`，非 OpenAI Images API key）
- 原始输出：`build/mascot_gen/qinghuan_mascot.png`（1254×1254 PNG，构建临时产物；最终资产在 `app/src/main/res/drawable-nodpi/`）
- 最终资产：
  - `app/src/main/res/drawable-nodpi/qinghuan_mascot.png`（512×512，页面/小票头像）
  - `app/src/main/res/drawable-nodpi/qinghuan_mascot_circle.webp`（256×256 RGBA WebP，由 `qinghuan_mascot.png` 经 Pillow 4x 超采样圆形蒙版裁切，供桌面小组件 RemoteViews 直接按资源 ID 引用，避免跨进程传输 Bitmap）
  - `app/src/main/res/drawable-nodpi/ic_launcher_art.png`（512×512，图标前景裁切）
- 旧资产 `mascot_tuan.png` 已移除；旧绵羊/存钱罐形象不再用于“清欢账本”。

## 设计说明

清欢账本取自苏轼“人间有味是清欢”。吉祥物为原创“清欢小仙童”：小发髻与玉簪、月白与青瓷色仙袍、流云飘带、祥云纹样，一手持小账册、一手持玉算盘，兼顾“仙气飘飘”的东方清爽感与记账可识别性；只作品牌形象，不做 AI 陪伴/自定义角色/虚拟宠物情感陪聊。

## 生成提示词摘要

> 为 Android 记账应用“清欢账本”设计原创 Q 版中国小仙童吉祥物，仙气飘飘但亲切。中性孩童形象，小发髻配玉簪，大眼温柔微笑，身穿月白与浅青瓷色飘逸仙袍，半透明流云飘带与祥云暗纹，一手拿象牙白小账册，一手拿玉与金色小算盘。3D 手办/瓷质质感，柔光棚拍，干净轮廓，高细节，居中留白，浅青瓷到象牙白雾气背景带柔光。配色：月白、青瓷绿、玉色、少量暖金。无文字、无字母、无水印、无额外人物、不模仿任何现有 IP 或品牌、不做虚拟宠物设定。1:1 方形，适合圆形头像并裁出应用图标。

## 处理过程

1. Codex CLI 调用内置 `imagegen` 生成上述 1254×1254 原图。
2. Python Pillow：原图等比缩放到 512×512 作为 `qinghuan_mascot.png`；裁切区域 `(250,100)-(1050,900)` 后缩放到 512×512 作为 `ic_launcher_art.png`。
3. 自适应图标背景色由 `#F7D8C8` 调整为与画面协调的 `#DCEBE7`；页面与小组件引用由 `mascot_tuan` 改为 `qinghuan_mascot`。

> 说明：图片为 AI 生成原创候选稿，正式上架前仍建议人工复核细节与品牌近似风险。

## 空态插图（2026-12-23）

- 工具：Antigravity `image-generator` 子代理（Nano Banana），以 `qinghuan_mascot.png` 为风格参考。
- 原始输出：`build/mascot_gen/raw_empty_bills.jpg`（1344×756 JPEG，构建临时产物）。
- 最终资产：`app/src/main/res/drawable-nodpi/illustration_empty_state.webp`（768×512，账单页空态），替换旧粉色存钱罐 `illustration_empty_state.png`。
- 提示词摘要：16:9 横幅 3D 桌面静物，无人物/动物/存钱罐；中央摊开的空白象牙宣纸账册（祥云压纹）、青瓷玉与暖金小算盘、青瓷茶盏与轻烟、白玉笔搁与毛笔；浅青瓷 `#E6F1ED` 到月白 `#F6F8F7` 雾气渐变、流云与柔光；无文字/字母/数字/水印/标志/人脸。
- 处理：Pillow 居中裁切为 3:2（1134×756），LANCZOS 缩放到 768×512，WebP quality 86 输出（约 22 KB）；资源名不变，`BillsScreen` 无需改代码。
