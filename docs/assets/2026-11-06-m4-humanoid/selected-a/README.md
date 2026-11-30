# M4 人形宠物 · 已选定方向 A 设计基线

2026-11-06 用户选定方向 A（经典女仆）。本目录是**设计基线**，不是最终游戏素材：
正式 32×48 帧图集与 256×384 立绘由 M4-2 按本基线（palette.json / atlas-spec.json）生成，
生成脚本：`frontend/scripts/assets/pet/humanoid_directions.py`（可重跑，输出逐字节一致）。

- `front.png` / `back.png` / `side.png`：32×48 1x 三视图（透明底）
- `*@8x.png`：8x nearest 预览（256×384）
- `portrait-256x384.png`：立绘样张（PetPage / 头像用）
- `palette.json`：逐色板（字母 → hex）
- `atlas-spec.json`：帧尺寸 / 锚点 / 方向 / clip / fps / 立绘规格

约束：不得改变发型、裙装、头饰、配色与比例；动画帧可从本 rig 派生（附加姿态层），
改设计需回到设计侧确认。第三方参考图不入库（仅风格讨论）。
