# 第三方来源与许可说明

本文件登记 PixRoom 在「网页视觉升级（2026-11，含 P1 增补）」中参考/复用过的第三方组件与素材。

## 1. Uiverse（https://uiverse.io）—— 直接复用，MIT

Uiverse 站点元素页均内嵌 MIT 文本；GitHub 镜像 [uiverse-io/galaxy](https://github.com/uiverse-io/galaxy) 为 MIT 许可。P1 增补中以下元素被**直接复用/改写**进本项目（文件头注释保留出处）：

| 元素（作者） | 元素页 | 本项目落点 | 复用方式 |
|---|---|---|---|
| Button by barisdogansutcu | https://uiverse.io/barisdogansutcu/heavy-dragon-15 | `frontend/src/components/ui/AppButton.vue` `variant="bevel"` | 复用 XP 立体按压机制（`outline: 1px dotted` 内缩 + 4 层 inset box-shadow、`:active` 交换明暗），颜色改为 PixRoom tokens |
| Tooltip by barisdogansutcu | https://uiverse.io/barisdogansutcu/plastic-dolphin-67 | `frontend/src/components/ui/PixelTooltip.vue` | 复用「box-shadow 画像素图 + hover 弹出」技法；像素图标为原创自绘，**未使用马里奥砖块/蘑菇等第三方 IP 美术** |
| Card by Praashoo7 | https://uiverse.io/Praashoo7/fat-horse-65 | `frontend/src/pages/NotFoundPage.vue` | 复用复古 CRT 电视/天线/屏幕结构思路与 CSS 片段，按像素语言改造（去大圆角/渐变/blend-mode/光晕，改 tokens 纯色 + 静态扫描线） |
| Loader by Subaashbala | https://uiverse.io/Subaashbala/tender-baboon-47 | `frontend/src/components/ui/PixelSceneLoader.vue` | 复用「横滚场景 loader」机制；场景与 16×16 像素小鲸为原创美术，**未使用 Flappy Bird 角色/管道** |

### MIT License 声明

以下版权声明来自上述 Uiverse 元素（MIT）：

```text
Copyright (c) 2026 barisdogansutcu (Barış Doğan Sütçü)  — heavy-dragon-15, plastic-dolphin-67
Copyright (c) 2026 Praashoo7 (Prashant)                 — fat-horse-65
Copyright (c) 2026 Subaashbala (Subaash)                — tender-baboon-47
```

```text
MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

> MIT 只覆盖上述元素代码；其中的第三方 IP 美术（如马里奥、Pac-Man、Flappy Bird 等）不随之授权，本项目均未使用。

## 2. LeiBox（https://leibox.pantoria.cn）—— 仅参考交互模式

- 许可状态（2026-11-06 核实）：GitHub 仓库 `leishifu666/LeiBox` 的 license 为 `NOASSERTION`；站点《来源与使用说明》写明「仅供学习使用」「不授权复制、分发或商业使用第三方内容」。
- 处理方式：**只参考交互机制，在 Vue 中从零实现**；未复制其 `.tsx`/CSS/演示 HTML/素材/「复刻提示词」。
- 另一现实原因：LeiBox 组件为 React + GSAP 实现，本项目为 Vue 3，直接搬用成本高于重写。

| 参考组件 | 链接 | 本项目落点 |
|---|---|---|
| 列表卡片堆叠切换 | https://leibox.pantoria.cn/docs/animations/collection-layout-morph | 首页社区精选三视图 + 探索页/个人页三视图（`useFlipMorph` 自行实现） |
| 点阵加载 | https://leibox.pantoria.cn/docs/animations/ai-generating | `PixelMatrixLoader.vue`（12×12 CSS 点阵） |
| 立体按压按钮 | https://leibox.pantoria.cn/docs/animations/tactile-push-button | `AppButton.vue` 通用按压态 |
| 流体提示气泡 | https://leibox.pantoria.cn/docs/animations/fluid-tooltip | 顶栏 hover/focus 流体滑块（P1）、移动端指示器 |
| 帆船滚动目录 | https://leibox.pantoria.cn/docs/animations/sailing-toc | 首页创作循环进度线、导航进度条 |
| 标签叠放展开 | https://leibox.pantoria.cn/docs/animations/stacked-metadata | 未纳入本期（P2 候选） |

## 3. 其他

- 字体 Fusion Pixel（OFL）与项目原创像素素材的许可见根 `README.md` 与素材生成脚本说明。
- 「网页视觉升级」文档：
  - 设计稿：`docs/23-web-upgrade.md`
  - 实施计划：已清理
  - 验收记录：已清理
  - 参考组件调研：已清理
- 零新增运行时依赖；未引入 Tailwind / GSAP / 动效库。
