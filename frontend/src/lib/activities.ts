/** Mirrors server ActivityType; parity is checked by the unit suite. */
export const ACTIVITIES = {
  "EXPLORE": {
    "label": "在房间里探索",
    "durationMs": 45000,
    "scenes": [
      "HOME"
    ],
    "actorClip": "explore"
  },
  "READ": {
    "label": "安静读书",
    "shortLabel": "阅读",
    "durationMs": 45000,
    "scenes": [
      "HOME",
      "GARDEN"
    ],
    "actorClip": "read"
  },
  "REST": {
    "label": "歇一会儿",
    "durationMs": 45000,
    "scenes": [
      "HOME",
      "GARDEN",
      "BEACH"
    ],
    "actorClip": "rest"
  },
  "LOOK_PLANTS": {
    "label": "看看花草",
    "durationMs": 45000,
    "scenes": [
      "GARDEN"
    ],
    "actorClip": "look_plants"
  },
  "WATCH_WAVES": {
    "label": "听海看浪",
    "durationMs": 45000,
    "scenes": [
      "BEACH"
    ],
    "actorClip": "watch_waves"
  },
  "COLLECT_SHELL": {
    "label": "寻找贝壳",
    "durationMs": 45000,
    "scenes": [
      "BEACH"
    ],
    "actorClip": "collect_shell"
  },
  "STARGAZE": {
    "label": "抬头看星星",
    "durationMs": 45000,
    "scenes": [
      "GARDEN"
    ],
    "actorClip": "stargaze"
  },
  "LOOK_UP": {
    "label": "抬头看看",
    "durationMs": 2500,
    "scenes": [
      "HOME"
    ],
    "actorClip": "look_up"
  },
  "MOVE": {
    "label": "慢慢走走",
    "durationMs": 100,
    "scenes": [
      "HOME",
      "GARDEN",
      "BEACH"
    ],
    "actorClip": "move"
  },
  "SEAT": {
    "label": "坐一会儿",
    "durationMs": 4000,
    "scenes": [
      "HOME",
      "GARDEN"
    ],
    "actorClip": "seat"
  },
  "SIT_SWING": {
    "label": "轻荡秋千",
    "durationMs": 4000,
    "scenes": [
      "GARDEN"
    ],
    "actorClip": "sit_swing"
  },
  "TOUCH_WATER": {
    "label": "摸摸海水",
    "durationMs": 3000,
    "scenes": [
      "BEACH"
    ],
    "actorClip": "touch_water"
  },
  "TOGGLE_LAMP": {
    "label": "拨亮台灯",
    "durationMs": 2000,
    "scenes": [
      "HOME"
    ],
    "actorClip": "toggle_lamp"
  },
  "WATCH": {
    "label": "静静看看",
    "durationMs": 4000,
    "scenes": [
      "HOME",
      "GARDEN",
      "BEACH"
    ],
    "actorClip": "watch"
  },
  "SLEEP": {
    "label": "安静睡觉",
    "durationMs": 45000,
    "scenes": [
      "HOME"
    ],
    "actorClip": "sleep"
  }
} as const
export function activityLabel(type: string): string { const activity=(ACTIVITIES as Record<string, {label: string;shortLabel?:string}>)[type]; return activity?.shortLabel ?? activity?.label ?? type }
